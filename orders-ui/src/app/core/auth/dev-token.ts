import { Injectable, computed, inject, signal } from '@angular/core';
import { Logger } from '../logging/logger';

/** The few claims we read from the token, only to SHOW them (never to decide access: order-service does that). */
export interface TokenInfo {
  /** Who the token is for: Entra's preferred_username / name, or the subject. */
  subject: string;
  /** When it expires. */
  expiresAt: Date;
}

/** The sessionStorage key. Visible in DevTools → Application → Session Storage → http://localhost:4200. */
const STORAGE_KEY = 'orders-ui.dev-token';

/**
 * DEVELOPMENT ONLY: holds an access token pasted from Postman, so step 2 can call protected endpoints before the
 * real Entra sign-in exists. Step 3 replaces all of this with MSAL.
 *
 * Who uses it:
 *  - me.ts (the Who am I page) calls set() / clear() and shows info() and isExpired();
 *  - dev-token-interceptor.ts reads token() for every outgoing API request.
 * Both get THE SAME instance (providedIn: 'root'), so they see the same signal: what the page stores is what the
 * interceptor sends.
 *
 * Where the token lives:
 *  - in a signal (memory), for this page view;
 *  - in sessionStorage, so it survives a reload; cleared when the tab closes.
 * It is never logged.
 *
 * Why this is not how production works: any script on the page can read sessionStorage (XSS), the token can't be
 * refreshed, and the user had to copy it by hand. MSAL handles the sign-in, keeps tokens and renews them silently;
 * a BFF (later) keeps them out of the browser entirely.
 *
 * Created with `npx ng generate service core/auth/dev-token`.
 */
@Injectable({ providedIn: 'root' })
export class DevToken {
  private readonly logger = inject(Logger);

  /**
   * The token itself. Private and writable: only this class changes it.
   * Starts with whatever sessionStorage holds, so after a page reload the token is back without pasting again.
   */
  private readonly tokenSignal = signal<string | null>(readStored());

  /** [me-flow 6] Read-only view of the raw token; the interceptor reads it for each outgoing request. */
  readonly token = this.tokenSignal.asReadonly();

  /**
   * [me-flow 4] Who the token is for and when it expires, decoded from the token.
   * computed() derives a value from other signals and re-runs when they change: set() or clear() updates it, and
   * the template (devToken.info()) re-renders. Null if there's no token or it isn't a readable JWT.
   */
  readonly info = computed(() => {
    const token = this.tokenSignal();
    return token ? decode(token) : null;
  });

  /** True once the expiry time has passed. Checked when called (it isn't a timer). */
  isExpired(): boolean {
    const info = this.info();
    return !!info && info.expiresAt.getTime() <= Date.now();
  }

  /** [me-flow 3] Stores a pasted token (called from me.ts useToken()). */
  set(rawToken: string): void {
    // Accept a pasted "Bearer eyJ..." too, and ignore surrounding whitespace and line breaks.
    const token = rawToken.trim().replace(/^Bearer\s+/i, '');
    this.tokenSignal.set(token); // memory: token() and info() now return the new values
    store(token); //               sessionStorage: survives a reload

    const info = decode(token);
    // The subject and expiry are fine to log; the token itself never is.
    this.logger.info(
      'auth',
      info
        ? `Dev token set for ${info.subject}, expires ${info.expiresAt.toLocaleTimeString()}`
        : 'Dev token set (not a readable JWT; order-service will decide)',
    );
  }

  /** Forgets the token (memory and sessionStorage). The next API call goes out without one: 401. */
  clear(): void {
    this.tokenSignal.set(null);
    store(null);
    this.logger.info('auth', 'Dev token cleared');
  }
}

/**
 * [me-flow 4] Reads the claims from a JWT.
 *
 * A JWT is three base64url parts separated by dots:  header . payload . signature
 *   header    {"alg":"RS256","kid":"..."}             which key signed it
 *   payload   {"oid":"...","scp":"...","exp":...}      the claims (who, for which API, until when)
 *   signature                                         proves the issuer (Entra) made it; checked by order-service
 *
 * The payload is only ENCODED, not encrypted: anyone holding the token can read it. That's why tokens must never be
 * logged or put in URLs. The signature is NOT checked here (the browser can't, and doesn't need to): this is only
 * for display; order-service verifies the signature before trusting any claim.
 */
function decode(token: string): TokenInfo | null {
  try {
    const payload = token.split('.')[1]; //                                   the middle part
    const base64 = payload.replace(/-/g, '+').replace(/_/g, '/'); //          base64url → standard base64
    const claims = JSON.parse(atob(base64)) as Record<string, unknown>; //   atob() decodes base64 to text
    // Entra user tokens carry preferred_username (the sign-in name); other issuers may only have sub.
    const subject = String(claims['preferred_username'] ?? claims['name'] ?? claims['sub'] ?? 'unknown');
    // exp is seconds since 1970 (JWT standard); JavaScript dates use milliseconds.
    return { subject, expiresAt: new Date(Number(claims['exp']) * 1000) };
  } catch {
    return null; // not three parts, not base64, not JSON: just "not readable"
  }
}

// sessionStorage can throw (e.g. storage disabled by the browser), so failures simply mean "not stored".
function readStored(): string | null {
  try {
    return sessionStorage.getItem(STORAGE_KEY);
  } catch {
    return null;
  }
}

function store(token: string | null): void {
  try {
    if (token) {
      sessionStorage.setItem(STORAGE_KEY, token);
    } else {
      sessionStorage.removeItem(STORAGE_KEY);
    }
  } catch {
    // ignore: the token still works for this page view (it's in the signal)
  }
}
