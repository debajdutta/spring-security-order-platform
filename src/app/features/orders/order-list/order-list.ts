import { ChangeDetectionStrategy, Component, OnDestroy, OnInit, inject } from '@angular/core';
import { Logger } from '../../../core/logging/logger';

/**
 * Orders page (/orders). Placeholder; step 2 lists the caller's orders from order-service.
 * Step 1.3: logs its lifecycle, so the console shows that the router creates the page when you open /orders
 * and destroys it when you leave.
 */
@Component({
  selector: 'app-order-list',
  imports: [],
  templateUrl: './order-list.html',
  styleUrl: './order-list.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrderList implements OnInit, OnDestroy {
  /** The same Logger instance App got: providedIn 'root' means one per application. */
  private readonly logger = inject(Logger);

  ngOnInit(): void {
    this.logger.debug('orders', 'Orders page created');
  }

  /** Runs just before Angular removes the component (here: when you navigate away). Clean-up goes here. */
  ngOnDestroy(): void {
    this.logger.debug('orders', 'Orders page destroyed');
  }
}
