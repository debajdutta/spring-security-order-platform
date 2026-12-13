/**
 * Step 3.4: the page to come back to after signing in (`/login?returnUrl=/orders`).
 *
 * The value comes from the URL, so anyone can put anything there. Accepting any URL would make /login an
 * "open redirect": a phishing link to our real sign-in that ends on the attacker's site. So only paths inside this
 * app are allowed: they must start with one '/', and not '//' or '/\' (browsers read both as another host).
 * Anything else falls back to /orders.
 */
export function safeReturnUrl(url: string | null | undefined): string {
  if (!url || !url.startsWith('/') || url.startsWith('//') || url.startsWith('/\\')) {
    return '/orders';
  }
  return url;
}
