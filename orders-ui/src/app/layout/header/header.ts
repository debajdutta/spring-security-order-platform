import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { BackendHealth } from '../../core/health/backend-health';

/** One entry in the navigation bar. An interface describes the shape of an object; it disappears at runtime. */
export interface NavLink {
  path: string;
  label: string;
}

/**
 * The top bar: application name, navigation links and the order-service status badge.
 * Created with `npx ng generate component layout/header` (4 files: .ts, .html, .scss, .spec.ts), then filled in.
 *
 * Step 1.4: the badge reads the BackendHealth service's status signal. The header doesn't know how the status is
 * found out; it only displays it, and a click asks the service to check again.
 */
@Component({
  selector: 'app-header',
  imports: [RouterLink, RouterLinkActive], // directives the template uses
  templateUrl: './header.html',
  styleUrl: './header.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Header {
  /** Required input: the parent must set it, or the template compiler reports an error. Read as appName(). */
  readonly appName = input.required<string>();

  /** protected: the template may use it; other classes may not. */
  protected readonly health = inject(BackendHealth);

  /** Data for the menu. Adding a page later means adding a line here (and a route), not more HTML. */
  protected readonly links: NavLink[] = [
    { path: '/orders', label: 'Orders' },
    { path: '/orders/new', label: 'New order' },
    { path: '/me', label: 'Who am I' },
  ];
}
