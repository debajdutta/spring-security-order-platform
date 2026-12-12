import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Order, OrderQuery, Page } from './order.model';

/**
 * The orders part of order-service's API: one method per endpoint, each returning a typed Observable.
 *
 * Like MeApi (2.1) it stays thin: no state, no subscribe, no token handling (devTokenInterceptor adds the token to
 * every /api/v1 call). Step 2.2 adds list(); step 2.3 adds create().
 *
 * Created with `npx ng generate service core/orders/order-api`.
 */
@Injectable({ providedIn: 'root' })
export class OrderApi {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = `${environment.apiBaseUrl}/orders`; // '/api/v1/orders'

  /**
   * [list-flow 4] GET /api/v1/orders?status=…&page=…&size=…&sort=id,desc  →  one page of orders.
   *
   * HttpParams builds the query string and encodes the values. It's IMMUTABLE: set() returns a new HttpParams,
   * so each call is chained (or re-assigned). status is left out entirely when not set, so order-service returns
   * every status.
   * sort=id,desc: newest first (Spring Data's "property,direction" format); order-service's default is id,asc.
   *
   * Phase 5 on the server side: order-service only returns orders in the caller's granted regions, and masks the
   * customer name for Readers. The UI doesn't filter anything itself.
   */
  list(query: OrderQuery): Observable<Page<Order>> {
    let params = new HttpParams().set('page', query.page).set('size', query.size).set('sort', 'id,desc');
    if (query.status) {
      params = params.set('status', query.status);
    }
    return this.http.get<Page<Order>>(this.baseUrl, { params });
  }
}
