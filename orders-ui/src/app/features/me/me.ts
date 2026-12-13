import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { Auth } from '../../core/auth/auth';
import { DevToken } from '../../core/auth/dev-token';
import { ApiError } from '../../core/http/api-error';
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
  /** Step 3.3: with Entra configured, the token comes from the Microsoft sign-in, not the paste box. */
  protected readonly auth = inject(Auth);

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
    // Step 3.3: signed in with Microsoft (the route guard made sure of it) → MSAL attaches the token: load now.
    if (this.auth.configured || this.devToken.token()) {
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
        this.logger.info(
          'me',
          `Signed in as ${me.user} (${me.issuer}), roles ${me.roles.join(',') || 'none'}`,
        );
      },
      // [me-flow 8] [error-flow 5] Any failure arrives here instead, already converted by errorInterceptor into an
      // ApiError with a sentence in .message (step 2.4). This page only adds what's specific to it.
      error: (err: ApiError) => {
        this.me.set(null);
        this.loading.set(false);
        // The template's @if (error(); as message) shows it.
        const hint = this.auth.configured
          ? 'Sign out and sign in again.'
          : 'Paste a new token from Postman.';
        this.error.set(err.status === 401 ? `${err.message} ${hint}` : err.message);
      },
    });
  }
}
