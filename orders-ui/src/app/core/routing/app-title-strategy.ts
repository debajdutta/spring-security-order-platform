import { Injectable, inject } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { RouterStateSnapshot, TitleStrategy } from '@angular/router';
import { Logger } from '../logging/logger';

/**
 * Replaces Angular's default TitleStrategy. The router calls updateTitle() after every successful navigation, so
 * this is one place to (1) format the browser tab title as "<page> | Orders UI" and (2) log each page visit,
 * without adding code to every page.
 *
 * Written by hand (the CLI has no generator for it). Registered in app.config.ts:
 *   { provide: TitleStrategy, useClass: AppTitleStrategy }
 * which tells DI: "whoever asks for TitleStrategy (the router does) gets an AppTitleStrategy".
 */
@Injectable({ providedIn: 'root' })
export class AppTitleStrategy extends TitleStrategy {
  private readonly title = inject(Title); // Angular's wrapper around document.title
  private readonly logger = inject(Logger);

  override updateTitle(snapshot: RouterStateSnapshot): void {
    // buildTitle() (inherited) finds the `title` of the deepest active route in app.routes.ts.
    const pageTitle = this.buildTitle(snapshot);
    this.title.setTitle(pageTitle ? `${pageTitle} | Orders UI` : 'Orders UI');
    // Path only: the query string and #fragment can carry secrets. Entra's answer arrives as
    // /redirect#code=...&state=... (step 3.2), and a sign-in code must never end up in a log.
    const path = snapshot.url.split(/[?#]/)[0];
    this.logger.info('router', `Navigated to ${path} (${pageTitle ?? 'no title'})`);
  }
}
