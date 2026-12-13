/**
 * Reads the claims (the middle part) of a JWT, for DISPLAY only. It doesn't check the signature: anyone can
 * decode a JWT, only the API's signature check proves it's genuine. Returns null if it isn't a readable JWT.
 */
export function decodeJwtClaims(token: string): Record<string, unknown> | null {
  const payload = token.split('.')[1];
  if (!payload) {
    return null;
  }
  try {
    // JWTs use base64url ('-' and '_' instead of '+' and '/', no '=' padding); atob() wants plain base64.
    const base64 = payload.replace(/-/g, '+').replace(/_/g, '/');
    const padded = base64 + '='.repeat((4 - (base64.length % 4)) % 4);
    const json = decodeURIComponent(
      Array.from(atob(padded), (ch) => '%' + ch.charCodeAt(0).toString(16).padStart(2, '0')).join(
        '',
      ),
    );
    const claims: unknown = JSON.parse(json);
    return typeof claims === 'object' && claims !== null
      ? (claims as Record<string, unknown>)
      : null;
  } catch {
    return null;
  }
}
