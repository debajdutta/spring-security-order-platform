import { safeReturnUrl } from './return-url';

describe('safeReturnUrl', () => {
  it('keeps paths inside the app, with their query strings', () => {
    expect(safeReturnUrl('/orders')).toBe('/orders');
    expect(safeReturnUrl('/orders/new')).toBe('/orders/new');
    expect(safeReturnUrl('/orders?status=NEW')).toBe('/orders?status=NEW');
  });

  it('refuses anything that could leave the app (open redirect), falling back to /orders', () => {
    for (const url of [
      'https://evil.example',
      '//evil.example',
      '/\\evil.example',
      'javascript:alert(1)',
      '',
      null,
      undefined,
    ]) {
      expect(safeReturnUrl(url)).withContext(String(url)).toBe('/orders');
    }
  });
});
