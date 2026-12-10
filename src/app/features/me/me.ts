import { ChangeDetectionStrategy, Component } from '@angular/core';

/**
 * Who am I page (/me). Placeholder in step 1.2; step 2 shows what order-service knows about the caller.
 */
@Component({
  selector: 'app-me',
  imports: [],
  templateUrl: './me.html',
  styleUrl: './me.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Me {}
