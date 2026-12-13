import { computed, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AccountInfo } from '@azure/msal-browser';
import { of, throwError } from 'rxjs';
import { fakeJwt } from '../../../testing/fake-jwt';
import { Auth } from '../../core/auth/auth';
import { Login } from './login';

/** A stand-in for the Auth service with the same public shape; tests set its signals directly. */
function fakeAuth(configured: boolean) {
  const account = signal<AccountInfo | null>(null);
  return {
    configured,
    account,
    signedIn: computed(() => account() !== null),
    idTokenClaims: computed(() => account()?.idTokenClaims ?? null),
    lastError: signal<string | null>(null),
    signIn: jasmine.createSpy('signIn'),
    signOut: jasmine.createSpy('signOut'),
    accessToken: jasmine.createSpy('accessToken'),
  };
}

describe('Login', () => {
  let fixture: ComponentFixture<Login>;
  let auth: ReturnType<typeof fakeAuth>;

  async function render(configured: boolean) {
    auth = fakeAuth(configured);
    await TestBed.configureTestingModule({
      imports: [Login],
      providers: [{ provide: Auth, useValue: auth }],
    }).compileComponents();
    fixture = TestBed.createComponent(Login);
    await fixture.whenStable();
  }

  const text = () => (fixture.nativeElement as HTMLElement).textContent ?? '';
  const button = (label: string) =>
    Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button')).find((b) =>
      b.textContent?.includes(label),
    ) as HTMLButtonElement;

  it('explains how to configure sign-in when there is no entra.json', async () => {
    await render(false);
    expect(text()).toContain('Sign-in is not configured');
    expect(button('Sign in with Microsoft')).toBeUndefined();
  });

  it('offers "Sign in with Microsoft" when signed out', async () => {
    await render(true);
    button('Sign in with Microsoft').click();
    expect(auth.signIn).toHaveBeenCalledWith(undefined); // opened directly: Auth falls back to /orders
  });

  it('came from a protected page: says where you will go, and passes that page on', async () => {
    await render(true);
    // In the app, withComponentInputBinding() sets this from /login?returnUrl=/orders/new.
    fixture.componentRef.setInput('returnUrl', '/orders/new');
    await fixture.whenStable();

    expect(text()).toContain('Sign in to continue to /orders/new');
    button('Sign in with Microsoft').click();
    expect(auth.signIn).toHaveBeenCalledWith('/orders/new');
  });

  it('shows the signed-in user and signs out', async () => {
    await render(true);
    auth.account.set({
      name: 'Alice Test',
      username: 'alice@test',
      idTokenClaims: {},
    } as AccountInfo);
    await fixture.whenStable();

    expect(text()).toContain('Signed in as Alice Test');
    button('Sign out').click();
    expect(auth.signOut).toHaveBeenCalled();
  });

  it('compares ID token and access token claims: different audiences', async () => {
    await render(true);
    auth.account.set({
      name: 'Alice Test',
      username: 'alice@test',
      idTokenClaims: { aud: 'spa-client-id', nonce: 'n-1' },
    } as unknown as AccountInfo);
    auth.accessToken.and.returnValue(
      of(fakeJwt({ aud: 'api://orders', scp: 'Orders.Read', azpacr: '0' })),
    );
    await fixture.whenStable();

    button('Compare').click();
    await fixture.whenStable();

    const rows = Array.from(
      (fixture.nativeElement as HTMLElement).querySelectorAll('table.claims tbody tr'),
    );
    const aud = rows.find((r) => r.textContent?.includes('aud'))!;
    expect(aud.textContent).toContain('spa-client-id');
    expect(aud.textContent).toContain('api://orders');
    expect(text()).toContain('Orders.Read');
  });


  it('says so when no access token can be fetched', async () => {
    await render(true);
    auth.account.set({ name: 'Alice Test', username: 'alice@test', idTokenClaims: {} } as AccountInfo);
    auth.accessToken.and.returnValue(throwError(() => new Error('interaction_required')));
    await fixture.whenStable();

    button('Compare').click();
    await fixture.whenStable();
    expect(text()).toContain('Could not get an access token');
  });

  it('shows expiry times as clock times, not raw seconds', async () => {
    await render(true);
    const exp = Math.floor(Date.now() / 1000) + 3600;
    auth.account.set({ name: 'A', username: 'a', idTokenClaims: { exp } } as unknown as AccountInfo);
    auth.accessToken.and.returnValue(of(fakeJwt({ exp })));
    await fixture.whenStable();

    button('Compare').click();
    await fixture.whenStable();
    const expRow = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('table.claims tbody tr')).find(
      (r) => r.querySelector('code')?.textContent === 'exp',
    )!;
    expect(expRow.textContent).toContain(new Date(exp * 1000).toLocaleTimeString());
    expect(expRow.textContent).not.toContain(String(exp));
  });
});
