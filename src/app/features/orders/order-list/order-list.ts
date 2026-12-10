import { ChangeDetectionStrategy, Component } from '@angular/core';

/**
 * Orders page (/orders). Placeholder in step 1.2; step 2 lists the caller's orders from order-service.
 */
@Component({
  selector: 'app-order-list',
  imports: [],
  templateUrl: './order-list.html',
  styleUrl: './order-list.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrderList {}
