import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';

/**
 * Shown for any URL the route table doesn't know (the '**' route).
 */
@Component({
  selector: 'app-not-found',
  imports: [RouterLink], // the template uses routerLink
  templateUrl: './not-found.html',
  styleUrl: './not-found.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NotFound {}
