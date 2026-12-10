import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { Header } from './layout/header/header';

/**
 * Root component: the shell every page sits in (header on top, the routed page below).
 * Step 1.2: no page state here any more; the router decides from the URL which page goes into <router-outlet>.
 */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, Header], // everything the template uses must be listed here
  templateUrl: './app.html',
  styleUrl: './app.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class App {}
