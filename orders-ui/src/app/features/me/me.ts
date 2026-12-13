import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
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
 *  - it DOESN'T build HTTP requests (MeApi does) or add the token (MsalInterceptor does, step 3.3);
 *  - it doesn't check sign-in either: the route's signedInGuard did that before the page was created.
 *
 * Step 3.4: the step-2 box for pasting a token is gone; the token always comes from the Microsoft sign-in.
 * Follow one call through the code: search for "[me-flow" (see the list at the top of me.html).
 */
@Component({
  selector: 'app-me',
  imports: [RouterLink], // the template's link to /login
  templateUrl: './me.html',
  styleUrl: './me.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Me implements OnInit {
  // Services from dependency injection: app-wide singletons (providedIn: 'root').
  private readonly meApi = inject(MeApi);
  private readonly logger = inject(Logger);

  // ---- Page state: written only by this class, read by the template --------------------------------------
  /** The answer from order-service, or null when there is none (yet). */
  protected readonly me = signal<MeResponse | null>(null);
  /** True while the request is on its way. */
  protected readonly loading = signal(false);
  /** A sentence for the user when something went wrong, else null. */
  protected readonly error = signal<string | null>(null);

  /** [me-flow 1] Runs once when the router creates the page (the guard has already made sure we're signed in). */
  ngOnInit(): void {
    this.load();
  }

  /**
   * [me-flow 2] Asks MeApi for the request and subscribes to it (also the Reload button).
   * meApi.get() only DESCRIBES the request (an Observable is lazy); subscribe() is what sends it.
   * On its way out the request passes the interceptors ([me-flow 4]); MsalInterceptor adds the token.
   */
  protected load(): void {
    this.loading.set(true);
    this.error.set(null);

    // subscribe({ next, error }): an observer object (the form RxJS recommends).
    this.meApi.get().subscribe({
      // [me-flow 6] 200 OK: the JSON body arrives here, already parsed and typed as MeResponse.
      next: (me) => {
        this.me.set(me); //          the template's @if (me(); as me) now shows the table
        this.loading.set(false); //  and hides "Loading…"
        // Roles and the issuer only: the user ID stays out of the logs (it identifies a person).
        this.logger.info('me', `Loaded (${me.issuer}), roles ${me.roles.join(',') || 'none'}`);
      },
      // [me-flow 6] [error-flow 5] Any failure arrives here instead, already converted by errorInterceptor into an
      // ApiError with a sentence in .message (step 2.4). This page only adds what's specific to it.
      error: (err: ApiError) => {
        this.me.set(null);
        this.loading.set(false);
        this.error.set(
          err.status === 401 ? `${err.message} Sign out and sign in again.` : err.message,
        );
      },
    });
  }
}
