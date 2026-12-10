import { ChangeDetectionStrategy, Component, input, output, signal } from '@angular/core';

/** One entry in the navigation bar. An interface describes the shape of an object; it disappears at runtime. */
export interface NavLink {
  path: string;
  label: string;
}

/**
 * The top bar: application name and navigation links.
 * Created with `npx ng generate component layout/header` (4 files: .ts, .html, .scss, .spec.ts), then filled in.
 *
 * Step 1.1 shows the three ways data moves in and out of a component:
 *  - input:  the parent passes the name in       <app-header appName="Orders UI" />
 *  - output: the header tells the parent a link was clicked   (navigate)="..."
 *  - state:  the header remembers which link is selected (a signal)
 * Step 1.2 replaces the click handling with the router (routerLink, routerLinkActive).
 */
@Component({
  selector: 'app-header', // the tag a parent template uses: <app-header />
  imports: [], // components/directives this template uses; @for, @if need no import
  templateUrl: './header.html',
  styleUrl: './header.scss',
  changeDetection: ChangeDetectionStrategy.OnPush, // re-render only for signals, inputs and template events
})
export class Header {
  /** Required input: the parent must set it, or the template compiler reports an error. Read as appName(). */
  readonly appName = input.required<string>();

  /** Output: an event the parent can listen to; the value is the path of the clicked link. */
  readonly navigate = output<string>();

  /** Data for the menu. Adding a page later means adding a line here, not more HTML. */
  protected readonly links: NavLink[] = [
    { path: '/orders', label: 'Orders' },
    { path: '/orders/new', label: 'New order' },
    { path: '/me', label: 'Who am I' },
  ];

  /** Component state: which link is highlighted. A signal, so the template updates when it changes. */
  protected readonly selected = signal('/orders');

  /** Called from the template on (click). */
  protected select(link: NavLink): void {
    this.selected.set(link.path);
    this.navigate.emit(link.path);
  }
}
