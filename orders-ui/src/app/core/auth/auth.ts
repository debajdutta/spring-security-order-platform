import { DestroyRef, Injectable, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MsalBroadcastService, MsalService } from '@azure/msal-angular';
import { AccountInfo, InteractionStatus } from '@azure/msal-browser';
import { Observable, filter, map, throwError } from 'rxjs';
import { Logger } from '../logging/logger';
import { ENTRA_CONFIG } from './entra-config';

/**
 * Step 3.2: the app's own sign-in service. Components use THIS, never MsalService directly:
 *  - one place that knows MSAL (swap it for a BFF in phase 8 and the pages don't change);
 *  - state as signals (account, signedIn) that templates read;
 *  - easy to replace with a fake in tests.
 *
 * Without entra.json, MSAL isn't provided at all: inject(..., { optional: true }) returns null, `configured` is
 * false, and every method does nothing. The app then works with the dev token only, as in step 2.
 *
 * Follow a sign-in through the code: search for "[login-flow".
 */
@Injectable({ providedIn: 'root' })
export class Auth {
  private readonly config = inject(ENTRA_CONFIG);
  private readonly msal = inject(MsalService, { optional: true });
  private readonly broadcast = inject(MsalBroadcastService, { optional: true });
  private readonly logger = inject(Logger);
  private readonly destroyRef = inject(DestroyRef);

  /** True when entra.json was found and MSAL is set up. Fixed for the app's lifetime, so a plain boolean. */
  readonly configured = this.config !== null && this.msal !== null;

  private readonly accountSignal = signal<AccountInfo | null>(null);
  /** The signed-in account (from the ID token), or null. */
  readonly account = this.accountSignal.asReadonly();
  readonly signedIn = computed(() => this.accountSignal() !== null);
  /** The ID token's claims: who signed in. MSAL has already validated the ID token. */
  readonly idTokenClaims = computed(() => this.accountSignal()?.idTokenClaims ?? null);

  private readonly errorSignal = signal<string | null>(null);
  /** The last sign-in error, for the login page. */
  readonly lastError = this.errorSignal.asReadonly();

  /**
   * [login-flow 5] Called once by App.ngOnInit. Two jobs:
   *  1. handleRedirectObservable(): after Entra sends the browser back, finish the sign-in: MSAL reads the answer,
   *     redeems the code with the PKCE verifier and caches the tokens. MANDATORY with redirects, on every start.
   *  2. inProgress$: when no sign-in is running any more, read the account from MSAL's cache.
   */
  start(): void {
    if (!this.msal || !this.broadcast) {
      this.logger.info('auth', 'Sign-in not configured (no entra.json): the dev token is used');
      return;
    }
    const msal = this.msal;

    msal.handleRedirectObservable().subscribe({
      next: (result) => {
        if (result?.account) {
          msal.instance.setActiveAccount(result.account);
          this.errorSignal.set(null);
          // No name or e-mail in the log: personal data stays out of logs.
          this.logger.info('auth', 'Signed in (redirect completed)');
        }
      },
      error: (err: unknown) => this.fail('Sign-in failed', err),
    });

    this.broadcast.inProgress$
      .pipe(
        filter((status) => status === InteractionStatus.None),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe(() => this.readAccount());
  }

  /**
   * [login-flow 3] Sends the browser to Microsoft's sign-in page (a full-page redirect, not a popup).
   * Asking for the order-service scopes now means the first access token can be fetched silently later.
   * MSAL adds openid, profile and offline_access itself (ID token + refresh token).
   */
  signIn(): void {
    if (!this.msal || !this.config) {
      return;
    }
    this.logger.info('auth', 'Redirecting to Microsoft sign-in');
    this.msal.loginRedirect({ scopes: [...this.config.apiScopes] }).subscribe({
      error: (err: unknown) => this.fail('Could not start sign-in', err),
    });
  }

  /** Clears MSAL's cache for this account and signs out at Entra too (a redirect; Entra comes back to /redirect). */
  signOut(): void {
    if (!this.msal) {
      return;
    }
    this.logger.info('auth', 'Signing out');
    this.msal.logoutRedirect({ account: this.accountSignal() ?? undefined }).subscribe({
      error: (err: unknown) => this.fail('Could not sign out', err),
    });
  }

  /**
   * An access token for order-service, from MSAL's cache, or silently renewed with the refresh token. Step 3.2 only
   * DISPLAYS its claims (login page); step 3.3 lets MsalInterceptor attach it to API calls.
   */
  accessToken(): Observable<string> {
    const account = this.accountSignal();
    if (!this.msal || !this.config || !account) {
      return throwError(() => new Error('Not signed in'));
    }
    return this.msal
      .acquireTokenSilent({ scopes: [...this.config.apiScopes], account })
      .pipe(map((result) => result.accessToken));
  }

  /** Picks the active account, or the first cached one (one user per tab in this app). */
  private readAccount(): void {
    const instance = this.msal!.instance;
    let account = instance.getActiveAccount();
    if (!account) {
      account = instance.getAllAccounts()[0] ?? null;
      if (account) {
        instance.setActiveAccount(account);
      }
    }
    this.accountSignal.set(account);
  }

  /** MSAL errors carry an errorCode (e.g. "user_cancelled"); show and log that, not the full object. */
  private fail(what: string, err: unknown): void {
    const code = (err as { errorCode?: string })?.errorCode;
    const message = code ? `${what} (${code})` : what;
    this.errorSignal.set(message);
    this.logger.error('auth', message);
  }
}
