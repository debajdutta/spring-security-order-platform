import { ChangeDetectionStrategy, Component } from '@angular/core';

/**
 * New order page (/orders/new). Placeholder in step 1.2; step 2 adds the create-order form.
 */
@Component({
  selector: 'app-order-create',
  imports: [],
  templateUrl: './order-create.html',
  styleUrl: './order-create.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrderCreate {}
