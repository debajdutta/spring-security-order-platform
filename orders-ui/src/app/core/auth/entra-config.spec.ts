import { ENTRA_CONFIG_URL, EntraConfig, isEntraConfig, loadEntraConfig } from './entra-config';

const valid: EntraConfig = {
  tenantId: 'tenant',
  clientId: 'client',
  authority: 'https://login.microsoftonline.com/tenant',
  redirectUri: 'http://localhost:4200/redirect',
  postLogoutRedirectUri: 'http://localhost:4200/redirect',
  apiScopes: ['api://x/Orders.Read', 'api://x/Orders.Write'],
};

/** A fetch() replacement that answers with the given body and status. */
function fakeFetch(body: string, status = 200) {
  return jasmine.createSpy('fetch').and.resolveTo(new Response(body, { status }));
}

describe('loadEntraConfig', () => {
  it('returns the settings when entra.json is valid, and asks for a fresh copy', async () => {
    const fetchFn = fakeFetch(JSON.stringify(valid));
    expect(await loadEntraConfig(fetchFn)).toEqual(valid);
    expect(fetchFn).toHaveBeenCalledWith(ENTRA_CONFIG_URL, { cache: 'no-store' });
  });

  it('returns null when the dev server answers with index.html (file missing)', async () => {
    expect(await loadEntraConfig(fakeFetch('<!doctype html><html></html>'))).toBeNull();
  });

  it('returns null for a 404', async () => {
    expect(await loadEntraConfig(fakeFetch('not found', 404))).toBeNull();
  });

  it('returns null when the request fails', async () => {
    const fetchFn = jasmine.createSpy('fetch').and.rejectWith(new TypeError('Failed to fetch'));
    expect(await loadEntraConfig(fetchFn)).toBeNull();
  });
});

describe('isEntraConfig', () => {
  it('rejects missing or empty fields', () => {
    expect(isEntraConfig({ ...valid, clientId: '' })).toBeFalse();
    expect(isEntraConfig({ ...valid, apiScopes: [] })).toBeFalse();
    const { redirectUri: _, ...withoutRedirect } = valid;
    expect(isEntraConfig(withoutRedirect)).toBeFalse();
    expect(isEntraConfig(null)).toBeFalse();
  });
});
