import { safeReturnUrl } from './return-url';

describe('safeReturnUrl', () => {
  const origin = 'http://localhost:4200';

  it('keeps paths inside the app, with their query strings', () => {
    expect(safeReturnUrl('/orders', origin)).toBe('/orders');
    expect(safeReturnUrl('/orders/new', origin)).toBe('/orders/new');
    expect(safeReturnUrl('/orders?status=NEW', origin)).toBe('/orders?status=NEW');
  });

  it('refuses anything that could leave the app (open redirect), falling back to /orders', () => {
    const attacks = [
      'https://evil.example',
      '//evil.example',
      '/\\evil.example', // browsers read '\' as '/'
      '/\t/evil.example', // browsers delete tabs and line breaks → '//evil.example'
      '/\n/evil.example',
      'javascript:alert(1)',
      '',
      null,
      undefined,
    ];
    for (const url of attacks) {
      expect(safeReturnUrl(url, origin)).withContext(JSON.stringify(url)).toBe('/orders');
    }
  });

  it('leaves encoded slashes encoded: still a path on our site', () => {
    expect(safeReturnUrl('/%2F%2Fevil.example', origin)).toBe('/%2F%2Fevil.example');
  });
});
