import { ChangeDetectionStrategy, Component, OnInit, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { Auth } from './core/auth/auth';
import { BackendHealth } from './core/health/backend-health';
import { Logger } from './core/logging/logger';
import { ErrorBanner } from './layout/error-banner/error-banner';
import { Header } from './layout/header/header';

/**
 * Root component: the shell every page sits in (header on top, the routed page below).
 * Step 1.4: checks once at start-up whether order-service is reachable; the header shows the result.
 * Step 3.2: also lets the Auth service finish a sign-in after Entra sends the browser back.
 */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, Header, ErrorBanner], // everything the template uses must be listed here
  templateUrl: './app.html',
  styleUrl: './app.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class App implements OnInit {
  /** inject() asks the injector for a Logger. Older style: constructor(private logger: Logger) {} */
  private readonly logger = inject(Logger);
  private readonly health = inject(BackendHealth);
  private readonly auth = inject(Auth);

  /** Lifecycle hook: runs once, after Angular has set the component's inputs and before the first render. */
  ngOnInit(): void {
    // [login-flow 4] On MSAL's redirect bridge page (/redirect) the app must not call MSAL or the API: the bridge
    // only hands Entra's answer back. window.location is fine here: we need the URL before the router has run.
    if (window.location.pathname.startsWith('/redirect')) {
      return;
    }
    this.logger.info('app', 'Started');
    this.health.check();
    this.auth.start(); // [login-flow 5]
  }
}
