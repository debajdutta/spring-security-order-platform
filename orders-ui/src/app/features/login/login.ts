import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { environment } from '../../../environments/environment';
import { Auth } from '../../core/auth/auth';
import { decodeJwtClaims } from '../../core/auth/jwt';

/** One row of the token comparison table. */
interface ClaimRow {
  claim: string;
  idToken: string;
  accessToken: string;
  why: string;
}

/** The claims worth comparing, and why each matters (see the interview notes on tokens). */
const CLAIMS: { claim: string; why: string }[] = [
  { claim: 'aud', why: 'Who the token is for: this app (ID) vs order-service (access)' },
  { claim: 'iss', why: 'Who issued it: your tenant, v2 endpoint' },
  { claim: 'exp', why: 'When it expires' },
  { claim: 'oid', why: "The user's stable ID (order-service: entra:<oid>)" },
  { claim: 'azp', why: 'Which app asked for the access token: this SPA' },
  { claim: 'azpacr', why: '0 = public client (no secret), as for every SPA' },
  { claim: 'scp', why: 'What this app may do for the user' },
  { claim: 'roles', why: 'What the user may do (app roles on the API)' },
  { claim: 'nonce', why: 'Ties the ID token to this sign-in' },
  { claim: 'ver', why: 'Token format version' },
];

/**
 * Sign in (/login), step 3.2: Sign in with Microsoft, who is signed in, and an ID token vs access token comparison.
 * All MSAL work happens in the Auth service; this page only shows state and calls its methods.
 */
@Component({
  selector: 'app-login',
  imports: [DatePipe],
  templateUrl: './login.html',
  styleUrl: './login.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Login {
  protected readonly auth = inject(Auth);

  /**
   * The ID vs access token table is a learning tool, so it's shown in development builds only (environment.production
   * is true in a production build, so the button stays hidden there). The access token belongs to the API.
   */
  protected readonly tokenTools = !environment.production;

  /**
   * Step 3.4: the page the guard stopped, from /login?returnUrl=/orders. withComponentInputBinding() (app.config.ts)
   * puts the query parameter into this input; undefined when /login was opened directly.
   */
  readonly returnUrl = input<string>();

  /** The access token's claims once the user asked for them (the token itself is never stored or logged). */
  private readonly accessClaims = signal<Record<string, unknown> | null>(null);
  protected readonly tokenError = signal<string | null>(null);

  /** When the ID token expires (exp is in seconds since 1970; Date wants milliseconds). */
  protected readonly idTokenExpires = computed(() => {
    const exp = this.auth.idTokenClaims()?.['exp'];
    return typeof exp === 'number' ? new Date(exp * 1000) : null;
  });

  /** The comparison table: recomputed when the account or the access-token claims change. */
  protected readonly rows = computed<ClaimRow[] | null>(() => {
    const id = this.auth.idTokenClaims() as Record<string, unknown> | null;
    const access = this.accessClaims();
    if (!id || !access) {
      return null;
    }
    return CLAIMS.map(({ claim, why }) => ({
      claim,
      idToken: show(id[claim], claim),
      accessToken: show(access[claim], claim),
      why,
    }));
  });

  /** [login-flow 6] Asks MSAL for an order-service access token (from its cache, or renewed silently). */
  protected showTokens(): void {
    this.tokenError.set(null);
    this.auth.accessToken().subscribe({
      next: (token) => this.accessClaims.set(decodeJwtClaims(token)),
      error: () => this.tokenError.set('Could not get an access token. Try signing in again.'),
    });
  }
}

/** Formats a claim for the table; '—' when the token doesn't have it. */
function show(value: unknown, claim: string): string {
  if (value === undefined || value === null) {
    return '—';
  }
  if (claim === 'exp' && typeof value === 'number') {
    return new Date(value * 1000).toLocaleTimeString();
  }
  return Array.isArray(value) ? value.join(', ') : String(value);
}
