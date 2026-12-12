import { DatePipe, DecimalPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, map, of, startWith, switchMap, tap } from 'rxjs';
import { Logger } from '../../../core/logging/logger';
import { ORDER_STATUSES, Order, OrderQuery, OrderStatus, Page } from '../../../core/orders/order.model';
import { OrderApi } from '../../../core/orders/order-api';

/** How many orders per page. */
const PAGE_SIZE = 10;

/** Everything the template needs about one load, in one object: exactly one of the three is "active". */
interface ListState {
  loading: boolean;
  page: Page<Order> | null;
  error: string | null;
}

/**
 * Orders page (/orders): the caller's orders from order-service, newest first, with a status filter and paging.
 *
 * How it loads data (the pattern to remember):
 *   the user's choices live in SIGNALS (status, pageIndex)
 *     → computed() combines them into one query
 *     → toObservable() turns the query signal into a stream that emits whenever it changes
 *     → switchMap() starts a request for each new query and CANCELS the previous one if it's still running
 *     → toSignal() turns the results back into a signal the template reads (and unsubscribes when the page closes)
 * Why switchMap: click "Next" three times quickly, and only the last page's answer is shown; the older requests are
 * cancelled (the Network tab shows them as "(canceled)"). Without it, a slow early answer could overwrite a newer one.
 *
 * Follow one load through the code: search for "[list-flow" (the README's 2.2 section lists the steps).
 */
@Component({
  selector: 'app-order-list',
  imports: [DatePipe, DecimalPipe, RouterLink], // date and number pipes; routerLink for the links in the messages
  templateUrl: './order-list.html',
  styleUrl: './order-list.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class OrderList {
  private readonly orderApi = inject(OrderApi);
  private readonly logger = inject(Logger);

  /** For the status dropdown in the template. */
  protected readonly statuses = ORDER_STATUSES;

  // ---- What the user chose ([list-flow 1] the template changes these) -------------------------------------
  /** Selected status, or '' for "all". */
  protected readonly status = signal<OrderStatus | ''>('');
  /** Zero-based page number, as order-service counts. */
  protected readonly pageIndex = signal(0);
  /** Bumped by "Reload" to fetch the same query again (a new number = a new query value). */
  private readonly reloadCount = signal(0);

  /**
   * [list-flow 2] One query object from the choices above. computed() re-runs whenever a signal it reads changes,
   * so changing the filter, the page or pressing Reload produces a new query.
   */
  private readonly query = computed<OrderQuery & { reload: number }>(() => ({
    status: this.status() || undefined, // '' → undefined → no status parameter → all statuses
    page: this.pageIndex(),
    size: PAGE_SIZE,
    reload: this.reloadCount(),
  }));

  /**
   * [list-flow 3] The data, as a signal the template reads: state().loading / .page / .error.
   * toObservable(query) emits the current query, then every new one.
   */
  protected readonly state = toSignal(
    toObservable(this.query).pipe(
      tap((q) => this.logger.debug('orders', `Loading page ${q.page + 1}, status ${q.status ?? 'all'}`)),
      // switchMap: for each query, switch to a new request; unsubscribing from the old one cancels it.
      switchMap((q) =>
        this.orderApi.list(q).pipe(
          // [list-flow 5] Success: turn the page into the state object.
          map((page): ListState => ({ loading: false, page, error: null })),
          tap((s) =>
            this.logger.info('orders', `Showing ${s.page?.content.length} of ${s.page?.totalElements} orders`),
          ),
          // [list-flow 5] Failure: an error state instead of breaking the stream (an error would end it for good).
          catchError((err: HttpErrorResponse) => of<ListState>({ loading: false, page: null, error: messageFor(err) })),
          // Emit "loading" first, before the answer arrives, so the template can show "Loading…".
          startWith<ListState>({ loading: true, page: null, error: null }),
        ),
      ),
    ),
    // What state() returns before the stream has emitted anything.
    { initialValue: { loading: true, page: null, error: null } as ListState },
  );

  /** Convenience for the template: "Page 2 of 5". */
  protected readonly pageLabel = computed(() => {
    const page = this.state().page;
    return page && page.totalPages > 0 ? `Page ${page.page + 1} of ${page.totalPages}` : '';
  });

  // ---- [list-flow 1] Called by the template ------------------------------------------------------------------
  protected setStatus(value: string): void {
    this.status.set(value as OrderStatus | '');
    this.pageIndex.set(0); // a new filter starts at the first page
  }

  protected previous(): void {
    this.pageIndex.update((n) => Math.max(0, n - 1)); // update(fn): new value from the old one
  }

  protected next(): void {
    this.pageIndex.update((n) => n + 1);
  }

  protected reload(): void {
    this.reloadCount.update((n) => n + 1);
  }
}

/** HTTP error → a sentence. Step 2.4 moves this into an error interceptor shared by every page. */
function messageFor(err: HttpErrorResponse): string {
  switch (err.status) {
    case 401:
      return 'Not signed in, or the token expired (401).';
    case 403:
      return 'Your token is not allowed to read orders (403): it needs the orders.read scope and a Reader, Writer or Admin role.';
    case 0:
      return 'No answer from order-service: is it running?';
    default:
      return `order-service answered ${err.status}.`;
  }
}
