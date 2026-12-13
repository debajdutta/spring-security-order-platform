import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { testOrder, testPage } from '../../../testing/test-orders';
import { Order, Page } from './order.model';
import { OrderApi } from './order-api';

describe('OrderApi', () => {
  let api: OrderApi;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(OrderApi);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('lists a page of orders, newest first, without a status filter', () => {
    const body = testPage([testOrder({ id: 2 }), testOrder({ id: 1 })]);
    let received: Page<Order> | undefined;
    api.list({ page: 0, size: 10 }).subscribe((page) => (received = page));

    // expectOne(fn) matches by a condition instead of the full URL (the query string varies).
    const req = httpMock.expectOne((r) => r.url === '/api/v1/orders');
    expect(req.request.method).toBe('GET');
    expect(req.request.params.get('page')).toBe('0');
    expect(req.request.params.get('size')).toBe('10');
    expect(req.request.params.get('sort')).toBe('id,desc');
    expect(req.request.params.has('status')).toBeFalse(); // no filter → parameter left out
    req.flush(body);

    expect(received).toEqual(body);
  });

  it('adds the status parameter when filtering', () => {
    api.list({ status: 'SHIPPED', page: 2, size: 10 }).subscribe();

    const req = httpMock.expectOne((r) => r.url === '/api/v1/orders');
    expect(req.request.urlWithParams).toBe('/api/v1/orders?page=2&size=10&sort=id,desc&status=SHIPPED');
    req.flush(testPage([]));
  });

  it('creates an order with POST and returns the saved one', () => {
    const request = { customerName: 'Jane Smith', product: 'Widget', quantity: 3, unitPrice: 9.5, region: 'EU' as const };
    let saved: Order | undefined;
    api.create(request).subscribe((order) => (saved = order));

    const req = httpMock.expectOne('/api/v1/orders');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual(request); // sent as JSON
    req.flush(testOrder({ id: 42 }), { status: 201, statusText: 'Created' });

    expect(saved?.id).toBe(42);
  });
});
