import { fakeJwt } from '../../../testing/fake-jwt';
import { decodeJwtClaims } from './jwt';

describe('decodeJwtClaims', () => {
  it('reads the payload', () => {
    const claims = decodeJwtClaims(fakeJwt({ aud: 'api://x', roles: ['Orders.Reader'] }));
    expect(claims).toEqual({ aud: 'api://x', roles: ['Orders.Reader'] });
  });

  it('decodes UTF-8 names (JWT payloads are UTF-8, atob() alone would garble them)', () => {
    // fakeJwt uses btoa(), which only takes Latin-1, so build this payload from UTF-8 bytes by hand.
    const bytes = new TextEncoder().encode(JSON.stringify({ name: 'José Müller' }));
    const payload = btoa(String.fromCharCode(...bytes))
      .replace(/\+/g, '-')
      .replace(/\//g, '_')
      .replace(/=+$/, '');
    expect(decodeJwtClaims(`x.${payload}.y`)).toEqual({ name: 'José Müller' });
  });

  it('returns null for something that is not a JWT', () => {
    expect(decodeJwtClaims('not-a-token')).toBeNull();
    expect(decodeJwtClaims('a.%%%.c')).toBeNull();
  });
});
