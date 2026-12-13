import { ChangeDetectionStrategy, Component, OnInit, inject } from '@angular/core';
import { broadcastResponseToMainFrame } from '@azure/msal-browser/redirect-bridge';
import { Logger } from '../../core/logging/logger';

/**
 * [login-flow 4] The "redirect bridge" (MSAL Browser v5): the page Entra sends the browser back to
 * (http://localhost:4200/redirect, registered by Terraform).
 *
 * Entra's answer (the authorization code) arrives in this page's URL. broadcastResponseToMainFrame():
 *  - after a full-page sign-in: stores the answer in sessionStorage and navigates back to the page that started
 *    the sign-in (/login), where Auth.start() → handleRedirectObservable() finishes it;
 *  - after a popup or a hidden iframe (silent renewal when the refresh token has expired): sends the answer to the
 *    main window over the BroadcastChannel API.
 *
 * Rules from the MSAL docs: this route must not be behind a guard, must not call the API or other MSAL methods
 * (App skips its start-up work here), and the page must be served from our own origin, never a CDN, because the
 * URL carries the code.
 */
@Component({
  selector: 'app-redirect',
  template: '<p>Completing sign-in…</p>',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Redirect implements OnInit {
  private readonly logger = inject(Logger);

  ngOnInit(): void {
    broadcastResponseToMainFrame().catch((err: unknown) => {
      // E.g. someone opened /redirect by hand: there's no answer in the URL to hand over.
      const code = (err as { errorCode?: string })?.errorCode ?? 'unknown';
      this.logger.warn('auth', `Redirect page: nothing to hand over (${code})`);
    });
  }
}
