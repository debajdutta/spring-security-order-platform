import { TestBed } from '@angular/core/testing';
import { MsalBroadcastService, MsalService } from '@azure/msal-angular';
import { AccountInfo, AuthenticationResult, InteractionStatus } from '@azure/msal-browser';
import { BehaviorSubject, of, throwError } from 'rxjs';
import { Auth } from './auth';
import { ENTRA_CONFIG, EntraConfig } from './entra-config';

const config: EntraConfig = {
  tenantId: 'tenant',
  clientId: 'client',
  authority: 'https://login.microsoftonline.com/tenant',
  redirectUri: 'http://localhost:4200/redirect',
  postLogoutRedirectUri: 'http://localhost:4200/redirect',
  apiScopes: ['api://x/Orders.Read', 'api://x/Orders.Write'],
};

const alice = { homeAccountId: 'h1', name: 'Alice Test', username: 'alice@test' } as AccountInfo;

describe('Auth', () => {
  describe('without entra.json (no MSAL providers)', () => {
    it('is not configured, start() does nothing, and nobody is signed in', () => {
      const auth = TestBed.inject(Auth);
      expect(auth.configured).toBeFalse();
      expect(() => auth.start()).not.toThrow();
      expect(auth.signedIn()).toBeFalse();
    });

    it('isSignedIn() is false, and signIn()/signOut() do nothing', () => {
      const auth = TestBed.inject(Auth);
      let signedIn: boolean | undefined;
      auth.isSignedIn().subscribe((v) => (signedIn = v));
      expect(signedIn).toBeFalse();
      expect(() => auth.signIn('/orders')).not.toThrow();
      expect(() => auth.signOut()).not.toThrow();
    });
  });

  describe('with MSAL', () => {
    // Fakes: only the parts of MsalService and MsalBroadcastService that Auth uses. No real redirects in tests.
    let active: AccountInfo | null;
    let cached: AccountInfo[];
    let redirectResult: AuthenticationResult | null;
    let inProgress: BehaviorSubject<InteractionStatus>;
    let msal: jasmine.SpyObj<MsalService>;

    beforeEach(() => {
      active = null;
      cached = [];
      redirectResult = null;
      inProgress = new BehaviorSubject<InteractionStatus>(InteractionStatus.Startup);
      const instance = {
        getActiveAccount: () => active,
        getAllAccounts: () => cached,
        setActiveAccount: (a: AccountInfo | null) => (active = a),
      };
      msal = jasmine.createSpyObj<MsalService>(
        'MsalService',
        ['handleRedirectObservable', 'loginRedirect', 'logoutRedirect', 'acquireTokenSilent'],
        { instance: instance as unknown as MsalService['instance'] },
      );
      msal.handleRedirectObservable.and.callFake(() => of(redirectResult));
      msal.loginRedirect.and.returnValue(of(undefined));
      msal.logoutRedirect.and.returnValue(of(undefined));

      TestBed.configureTestingModule({
        providers: [
          { provide: ENTRA_CONFIG, useValue: config },
          { provide: MsalService, useValue: msal },
          { provide: MsalBroadcastService, useValue: { inProgress$: inProgress.asObservable() } },
        ],
      });
    });

    it('finishes a redirect sign-in: the account from the answer becomes active and is shown', () => {
      redirectResult = { account: alice } as AuthenticationResult;
      const auth = TestBed.inject(Auth);
      auth.start();
      inProgress.next(InteractionStatus.None); // MSAL: nothing running any more

      expect(auth.configured).toBeTrue();
      expect(auth.account()).toBe(alice);
      expect(auth.signedIn()).toBeTrue();
    });

    it('picks up an account already in the cache (e.g. after a page reload)', () => {
      cached = [alice];
      const auth = TestBed.inject(Auth);
      auth.start();
      inProgress.next(InteractionStatus.None);
      expect(auth.account()).toBe(alice);
    });

    it('waits until no sign-in is running before reading the account', () => {
      cached = [alice];
      const auth = TestBed.inject(Auth);
      auth.start();
      inProgress.next(InteractionStatus.HandleRedirect);
      expect(auth.account()).toBeNull();
    });

    it('shows the error code when finishing the sign-in fails', () => {
      msal.handleRedirectObservable.and.returnValue(
        throwError(() => ({ errorCode: 'access_denied' })),
      );
      const auth = TestBed.inject(Auth);
      auth.start();
      expect(auth.lastError()).toBe('Sign-in failed (access_denied)');
    });

    it('signIn() redirects to Microsoft asking for the order-service scopes, coming back to /orders by default', () => {
      TestBed.inject(Auth).signIn();
      expect(msal.loginRedirect).toHaveBeenCalledWith({
        scopes: config.apiScopes,
        redirectStartPage: `${window.location.origin}/orders`,
      });
    });

    it('signIn(returnUrl) comes back to the page the guard stopped, but never to another site', () => {
      const auth = TestBed.inject(Auth);
      auth.signIn('/orders/new');
      expect(msal.loginRedirect.calls.mostRecent().args[0]?.redirectStartPage).toBe(`${window.location.origin}/orders/new`);
      auth.signIn('https://evil.example/');
      expect(msal.loginRedirect.calls.mostRecent().args[0]?.redirectStartPage).toBe(`${window.location.origin}/orders`);
    });

    it('isSignedIn() waits for MSAL to finish starting, then checks the cache', () => {
      cached = [alice];
      let signedIn: boolean | undefined;
      TestBed.inject(Auth)
        .isSignedIn()
        .subscribe((v) => (signedIn = v));
      expect(msal.handleRedirectObservable).toHaveBeenCalled();
      expect(signedIn).toBeTrue();
    });

    it('isSignedIn() is false with an empty cache, or when MSAL fails to start', () => {
      const auth = TestBed.inject(Auth);
      let signedIn: boolean | undefined;
      auth.isSignedIn().subscribe((v) => (signedIn = v));
      expect(signedIn).toBeFalse();

      msal.handleRedirectObservable.and.returnValue(throwError(() => new Error('boom')));
      auth.isSignedIn().subscribe((v) => (signedIn = v));
      expect(signedIn).toBeFalse();
    });

    it('signOut() signs out the current account', () => {
      cached = [alice];
      const auth = TestBed.inject(Auth);
      auth.start();
      inProgress.next(InteractionStatus.None);
      auth.signOut();
      expect(msal.logoutRedirect).toHaveBeenCalledWith({ account: alice });
    });

    it('accessToken() asks MSAL silently for the order-service scopes and returns the token', () => {
      cached = [alice];
      msal.acquireTokenSilent.and.returnValue(
        of({ accessToken: 'token-123' } as AuthenticationResult),
      );
      const auth = TestBed.inject(Auth);
      auth.start();
      inProgress.next(InteractionStatus.None);

      let token = '';
      auth.accessToken().subscribe((t) => (token = t));
      expect(token).toBe('token-123');
      expect(msal.acquireTokenSilent).toHaveBeenCalledWith({
        scopes: config.apiScopes,
        account: alice,
      });
    });

    it('shows an error when the redirect to Microsoft or the sign-out cannot start', () => {
      msal.loginRedirect.and.returnValue(throwError(() => ({ errorCode: 'interaction_in_progress' })));
      msal.logoutRedirect.and.returnValue(throwError(() => ({ errorCode: 'network_error' })));
      const auth = TestBed.inject(Auth);

      auth.signIn();
      expect(auth.lastError()).toBe('Could not start sign-in (interaction_in_progress)');
      auth.signOut();
      expect(auth.lastError()).toBe('Could not sign out (network_error)');
    });

    it('accessToken() fails when nobody is signed in', () => {
      let failed = false;
      TestBed.inject(Auth)
        .accessToken()
        .subscribe({ error: () => (failed = true) });
      expect(failed).toBeTrue();
    });
  });
});
