/**
 * Step 3.4: the page to come back to after signing in (`/login?returnUrl=/orders`).
 *
 * The value comes from the URL, so anyone can put anything there. Accepting any URL would make /login an
 * "open redirect": a phishing link through our real sign-in that ends on the attacker's site.
 *
 * Why not just check "starts with one '/'": browsers' URL parsers are forgiving. They treat '\' like '/', and they
 * silently DELETE tabs and line breaks, so '/<tab>/evil.example' passes a string check but becomes
 * '//evil.example' = another host. So we let the browser's own parser decide: resolve the value against our
 * origin and accept it only if the result is still on our origin. Anything else falls back to /orders.
 *
 * (The Angular router can't leave the app, but this URL is used by MSAL for a full-page navigation after
 * sign-in, so the router doesn't protect us here.)
 */
export function safeReturnUrl(url: string | null | undefined, origin = window.location.origin): string {
  const fallback = '/orders';
  if (!url || !url.startsWith('/')) {
    return fallback; // only paths: no "https://...", no "javascript:..."
  }
  try {
    const resolved = new URL(url, origin);
    if (resolved.origin !== origin) {
      return fallback; // '//evil', '/\evil', '/<tab>/evil' all end up here
    }
    return resolved.pathname + resolved.search + resolved.hash;
  } catch {
    return fallback;
  }
}
