import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { CreateOrderRequest, Order, OrderQuery, Page } from './order.model';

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

  /**
   * [form-flow 4] POST /api/v1/orders with the new order as JSON  →  201 Created, body = the saved order (with its id,
   * status CREATED, totalAmount, createdBy...). HttpClient turns the object into JSON and sets
   * Content-Type: application/json by itself.
   *
   * Phase 5 on the server: creating needs the orders.write scope AND the Writer (or Admin) role, and the region must
   * be one you were granted; otherwise 403. Invalid fields → 400 with Problem Details listing them.
   */
  create(request: CreateOrderRequest): Observable<Order> {
    return this.http.post<Order>(this.baseUrl, request);
  }
}
