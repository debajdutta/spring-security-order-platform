import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { testOrder, testPage } from '../../../../testing/test-orders';
import { errorInterceptor } from '../../../core/http/error-interceptor';
import { OrderList } from './order-list';

describe('OrderList (Orders page)', () => {
  let fixture: ComponentFixture<OrderList>;
  let httpMock: HttpTestingController;
  let page: HTMLElement;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [OrderList],
      // errorInterceptor as in the app: the page receives ApiErrors, not raw HttpErrorResponses.
      providers: [provideRouter([]), provideHttpClient(withInterceptors([errorInterceptor])), provideHttpClientTesting()],
    }).compileComponents();
    httpMock = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(OrderList);
    page = fixture.nativeElement as HTMLElement;
    await fixture.whenStable(); // the first query is sent as soon as the page renders
  });

  afterEach(() => httpMock.verify());

  /** The one open request to /api/v1/orders (fails the test if there are none or several). */
  function ordersRequest(): TestRequest {
    return httpMock.expectOne((r) => r.url === '/api/v1/orders');
  }

  async function answer(body: object): Promise<void> {
    ordersRequest().flush(body);
    await fixture.whenStable();
  }

  it('shows "Loading…" until the answer arrives, then one row per order', async () => {
    expect(page.textContent).toContain('Loading');

    await answer(testPage([testOrder({ id: 2, customerName: 'J*** S***', unitPrice: 1234.5 }), testOrder({ id: 1 })]));

    const rows = page.querySelectorAll('tbody tr');
    expect(rows.length).toBe(2);
    expect(rows[0].textContent).toContain('J*** S***'); // masked name shown as received
    expect(rows[0].textContent).toContain('1,234.50'); // number pipe: 2 decimals, thousands separator
    expect(page.textContent).toContain('2 orders');
  });

  it('filtering by status asks order-service again, from the first page', async () => {
    await answer(testPage([testOrder()]));

    const select = page.querySelector('select')!;
    select.value = 'SHIPPED';
    select.dispatchEvent(new Event('change')); // what the browser does when the user picks an option
    await fixture.whenStable();

    const req = ordersRequest();
    expect(req.request.params.get('status')).toBe('SHIPPED');
    expect(req.request.params.get('page')).toBe('0');
    req.flush(testPage([]));
  });

  it('Next asks for the next page; Previous is disabled on the first page', async () => {
    await answer(testPage([testOrder()], 0, 10, 25)); // 25 orders → 3 pages

    const [previous, next] = Array.from(page.querySelectorAll<HTMLButtonElement>('.pager button'));
    expect(previous.disabled).toBeTrue();
    expect(page.textContent).toContain('Page 1 of 3');

    next.click();
    await fixture.whenStable();
    expect(ordersRequest().request.params.get('page')).toBe('1');
  });

  it('cancels a request that is still running when a new one starts (switchMap)', async () => {
    const first = ordersRequest(); // page 0, not answered yet
    page.querySelector<HTMLButtonElement>('.toolbar button')!.click(); // Reload
    await fixture.whenStable();

    expect(first.cancelled).toBeTrue();
    ordersRequest().flush(testPage([]));
  });

  it('explains an empty result (no region grants)', async () => {
    await answer(testPage([]));
    expect(page.querySelector('.empty')?.textContent).toContain('regions');
  });

  it('shows a message instead of the table on 401', async () => {
    ordersRequest().flush(null, { status: 401, statusText: 'Unauthorized' });
    await fixture.whenStable();

    expect(page.querySelector('[role=alert]')?.textContent).toContain('401');
    expect(page.querySelector('table')).toBeNull();
  });
});
