import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { DevToken } from '../../core/auth/dev-token';
import { Logger } from '../../core/logging/logger';
// The model and this component are both called "Me", so the model is imported under another name.
import { Me as MeResponse } from '../../core/me/me.model';
import { MeApi } from '../../core/me/me-api';

/**
 * Who am I (/me): shows what order-service knows about the caller (GET /api/v1/me).
 *
 * What this component does, and what it leaves to others:
 *  - it OWNS the page state: three signals (data, loading, error); the template shows one of them;
 *  - it DOESN'T build HTTP requests (MeApi does) or add the token (devTokenInterceptor does);
 *  - in step 2.1 it also offers a box to paste an access token, until the Entra sign-in exists (step 3).
 *
 * Follow one call through the code: search for "[me-flow" (see the list at the top of me.html).
 */
@Component({
  selector: 'app-me',
  imports: [DatePipe], // pipes used in the template are imported like components
  templateUrl: './me.html',
  styleUrl: './me.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Me implements OnInit {
  // Services from dependency injection. All three are app-wide singletons (providedIn: 'root').
  private readonly meApi = inject(MeApi);
  private readonly logger = inject(Logger);
  /** protected: the template reads devToken.info() and devToken.isExpired(). */
  protected readonly devToken = inject(DevToken);

  // ---- Page state: written only by this class, read by the template --------------------------------------
  /** The answer from order-service, or null when there is none (yet). */
  protected readonly me = signal<MeResponse | null>(null);
  /** True while the request is on its way. */
  protected readonly loading = signal(false);
  /** A sentence for the user when something went wrong, else null. */
  protected readonly error = signal<string | null>(null);

  /**
   * Runs once when the router creates the page. If a token is already stored (pasted earlier, then the page was
   * reloaded: DevToken read it back from sessionStorage), call /me straight away.
   */
  ngOnInit(): void {
    if (this.devToken.token()) {
      this.load();
    }
  }

  /**
   * [me-flow 2] Called by the "Use token" button with the textarea's text (me.html, [me-flow 1]).
   * Stores the token, then calls /me with it.
   */
  protected useToken(raw: string): void {
    if (!raw.trim()) {
      this.error.set('Paste a token first.');
      return;
    }
    this.devToken.set(raw); // → [me-flow 3] in dev-token.ts
    this.load(); //            → [me-flow 5] below
  }

  /** "Forget token": removes it from memory and sessionStorage and clears the page. */
  protected forgetToken(): void {
    this.devToken.clear();
    this.me.set(null);
    this.error.set(null);
  }

  /**
   * [me-flow 5] Asks MeApi for the request and subscribes to it.
   * meApi.get() only DESCRIBES the request (an Observable is lazy); subscribe() is what sends it.
   * On its way out the request passes the interceptors ([me-flow 6]), which add the token.
   */
  protected load(): void {
    this.loading.set(true);
    this.error.set(null);

    // subscribe({ next, error }): an observer object (the form RxJS recommends).
    this.meApi.get().subscribe({
      // [me-flow 8] 200 OK: the JSON body arrives here, already parsed and typed as MeResponse.
      next: (me) => {
        this.me.set(me); //          the template's @if (me(); as me) now shows the table
        this.loading.set(false); //  and hides "Loading…"
        this.logger.info('me', `Signed in as ${me.user} (${me.issuer}), roles ${me.roles.join(',') || 'none'}`);
      },
      // [me-flow 8] Any error status (401, 403, 500...) or no answer at all (status 0) arrives here instead.
      error: (err: HttpErrorResponse) => {
        this.me.set(null);
        this.loading.set(false);
        this.error.set(messageFor(err)); // the template's @if (error(); as message) shows it
      },
    });
  }
}

/**
 * Turns an HTTP error into something a person can act on. A plain function outside the class: it needs no state.
 * Step 2.4 moves this into an error interceptor so every page gets the same messages.
 */
function messageFor(err: HttpErrorResponse): string {
  switch (err.status) {
    case 401: // order-service: "I don't accept this token" (none, expired, bad signature, unknown issuer)
      return 'order-service rejected the token (401): it is missing, expired, or from an issuer order-service does not trust. Get a new one in Postman.';
    case 403: // order-service: "I know who you are, but you may not do this" (scope or role missing)
      return 'The token is valid but not allowed to do this (403): check its scopes and roles.';
    case 0: // no HTTP answer at all: network down, or the request never reached a server
      return 'No answer from order-service: is it running?';
    default:
      return `order-service answered ${err.status}.`;
  }
}
