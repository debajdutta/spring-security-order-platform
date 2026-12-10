import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';

/** One entry in the navigation bar. An interface describes the shape of an object; it disappears at runtime. */
export interface NavLink {
  path: string;
  label: string;
}

/**
 * The top bar: application name and navigation links.
 * Created with `npx ng generate component layout/header` (4 files: .ts, .html, .scss, .spec.ts), then filled in.
 *
 * Step 1.2: the links are router links. The URL is now the single source of truth for "which page is open",
 * so the `selected` signal, the `select()` method and the `navigate` output from step 1.1 are gone:
 * routerLink changes the URL, routerLinkActive highlights the link that matches it.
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

  /** Data for the menu. Adding a page later means adding a line here (and a route), not more HTML. */
  protected readonly links: NavLink[] = [
    { path: '/orders', label: 'Orders' },
    { path: '/orders/new', label: 'New order' },
    { path: '/me', label: 'Who am I' },
  ];
}
