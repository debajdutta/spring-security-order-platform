import { TestBed } from '@angular/core/testing';

import { fakeJwt } from '../../../testing/fake-jwt';
import { DevToken } from './dev-token';

describe('DevToken', () => {
  let service: DevToken;

  beforeEach(() => {
    sessionStorage.clear(); // each test starts without a stored token
    TestBed.configureTestingModule({});
    service = TestBed.inject(DevToken);
  });

  afterEach(() => sessionStorage.clear());

  it('starts empty', () => {
    expect(service.token()).toBeNull();
    expect(service.info()).toBeNull();
  });

  it('reads who the token is for and when it expires (without checking the signature)', () => {
    const exp = Math.floor(Date.now() / 1000) + 3600;
    service.set(fakeJwt({ preferred_username: 'penn@example.com', exp }));

    expect(service.info()?.subject).toBe('penn@example.com');
    expect(service.info()?.expiresAt.getTime()).toBe(exp * 1000);
    expect(service.isExpired()).toBeFalse();
  });

  it('accepts a pasted "Bearer ..." and trims it', () => {
    const jwt = fakeJwt({ sub: 'x', exp: 1 });
    service.set(`  Bearer ${jwt}\n`);
    expect(service.token()).toBe(jwt);
  });

  it('knows when the token has expired', () => {
    service.set(fakeJwt({ sub: 'x', exp: Math.floor(Date.now() / 1000) - 60 }));
    expect(service.isExpired()).toBeTrue();
  });

  it('keeps the token in sessionStorage (survives a reload) and clear() removes it', () => {
    service.set(fakeJwt({ sub: 'x', exp: 1 }));
    expect(sessionStorage.getItem('orders-ui.dev-token')).toBeTruthy();

    service.clear();
    expect(service.token()).toBeNull();
    expect(sessionStorage.getItem('orders-ui.dev-token')).toBeNull();
  });

  it('copes with something that is not a JWT', () => {
    service.set('not-a-jwt');
    expect(service.token()).toBe('not-a-jwt');
    expect(service.info()).toBeNull();
  });
});
