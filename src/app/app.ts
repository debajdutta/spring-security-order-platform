import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { Header } from './layout/header/header';

/**
 * Root component: the shell every page sits in (header on top, the page below).
 * Step 1.1: the 344-line welcome page is gone; the header is our first own component.
 */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, Header], // everything the template uses must be listed here
  templateUrl: './app.html',
  styleUrl: './app.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class App {
  /** Which page the header says was chosen. Temporary: in step 1.2 the router (the URL) takes over. */
  protected readonly currentPage = signal('/orders');

  /** Handles the header's (navigate) output. */
  protected onNavigate(path: string): void {
    this.currentPage.set(path);
  }
}
