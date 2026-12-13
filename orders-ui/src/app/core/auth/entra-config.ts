import { InjectionToken } from '@angular/core';

/**
 * Step 3.2: the Entra settings the app needs to sign users in. Written by Terraform (infra/entra-spa) to
 * `public/entra.json`, which is git-ignored, and loaded by main.ts BEFORE Angular starts ([login-flow 1]).
 *
 * Why a JSON file fetched at runtime, not an environment.ts file:
 *  - the same build works everywhere: each deployment serves its own entra.json next to index.html
 *    ("build once, deploy many");
 *  - `ng test` and fresh clones work without it: no file → no MSAL → the app starts and /login explains the setup.
 *    (A file swapped in by angular.json "fileReplacements" would break both, because the test build uses the
 *    development configuration too.)
 *
 * None of these values is a secret: a SPA has no client secret, and the browser sees all of this anyway. They're
 * kept out of git so tenant and client IDs don't end up in a public repo.
 */
export interface EntraConfig {
  /** Directory (tenant) ID. */
  tenantId: string;
  /** The SPA's client (application) ID: `ssop-orders-ui`, created in step 3.1. */
  clientId: string;
  /** Where to sign in: https://login.microsoftonline.com/<tenantId> (single tenant). */
  authority: string;
  /** Where Entra sends the browser back: the /redirect page. Must match the app registration EXACTLY. */
  redirectUri: string;
  /** Where Entra sends the browser after sign-out: /login (step 3.4), so signing out doesn't start a new sign-in. */
  postLogoutRedirectUri: string;
  /** The order-service scopes: api://<API client ID>/Orders.Read and .../Orders.Write. */
  apiScopes: string[];
}

/**
 * DI token for the settings: null when the app runs without Entra (no entra.json).
 * The default factory returns null, so tests and components can inject it without any setup.
 */
export const ENTRA_CONFIG = new InjectionToken<EntraConfig | null>('ENTRA_CONFIG', {
  factory: () => null,
});

/** Served from the `public/` folder by `ng serve` and copied into `dist/` by `ng build`. */
export const ENTRA_CONFIG_URL = '/entra.json';

/**
 * [login-flow 1] Loads the settings, or returns null when they're missing or incomplete. Never throws: a missing
 * entra.json just means "no sign-in", not a broken app.
 *
 * Note: for a file that doesn't exist, `ng serve` answers 200 with index.html (the SPA fallback, see step 1.2), so
 * "response.ok" alone isn't enough: JSON.parse fails on HTML and we return null.
 *
 * @param fetchFn replaceable in tests; the default calls the browser's fetch().
 */
export async function loadEntraConfig(
  fetchFn: (url: string, init?: RequestInit) => Promise<Response> = (url, init) => fetch(url, init),
): Promise<EntraConfig | null> {
  try {
    // no-store: always read the current file (after a terraform apply the values may change).
    const response = await fetchFn(ENTRA_CONFIG_URL, { cache: 'no-store' });
    if (!response.ok) {
      return null;
    }
    const data: unknown = JSON.parse(await response.text());
    return isEntraConfig(data) ? data : null;
  } catch {
    return null; // network error, or HTML instead of JSON
  }
}

/** A type guard: checks the shape at runtime, and tells TypeScript "data is an EntraConfig" when it returns true. */
export function isEntraConfig(data: unknown): data is EntraConfig {
  if (typeof data !== 'object' || data === null) {
    return false;
  }
  const c = data as Record<string, unknown>;
  const texts = ['tenantId', 'clientId', 'authority', 'redirectUri', 'postLogoutRedirectUri'];
  return (
    texts.every((key) => typeof c[key] === 'string' && (c[key] as string).length > 0) &&
    Array.isArray(c['apiScopes']) &&
    c['apiScopes'].length > 0 &&
    c['apiScopes'].every((scope) => typeof scope === 'string')
  );
}
