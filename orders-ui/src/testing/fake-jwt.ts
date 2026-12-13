/**
 * Builds an UNSIGNED JWT-shaped string for tests: header.payload.signature, base64url-encoded.
 * Good enough for code that only reads the payload (decodeJwtClaims, the /login claims table); order-service would
 * reject it.
 */
export function fakeJwt(claims: Record<string, unknown>): string {
  const encode = (value: object) =>
    btoa(JSON.stringify(value)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
  return `${encode({ alg: 'none', typ: 'JWT' })}.${encode(claims)}.signature`;
}
