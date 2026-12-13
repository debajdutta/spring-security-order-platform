import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';

import { testOrder } from '../../../../testing/test-orders';
import { errorInterceptor } from '../../../core/http/error-interceptor';
import { OrderCreate } from './order-create';

describe('OrderCreate (New order form)', () => {
  let fixture: ComponentFixture<OrderCreate>;
  let httpMock: HttpTestingController;
  let page: HTMLElement;
  let navigate: jasmine.Spy;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [OrderCreate],
      // errorInterceptor as in the app: the page receives ApiErrors, not raw HttpErrorResponses.
      providers: [provideRouter([]), provideHttpClient(withInterceptors([errorInterceptor])), provideHttpClientTesting()],
    }).compileComponents();
    httpMock = TestBed.inject(HttpTestingController);
    // Watch Router.navigate without really navigating; .and.resolveTo(true) returns a resolved Promise like the real one.
    navigate = spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true);
    fixture = TestBed.createComponent(OrderCreate);
    page = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  });

  afterEach(() => httpMock.verify());

  /** Types into an input or picks an option, the way the browser reports it to Angular. */
  function fill(id: string, value: string): void {
    const el = page.querySelector<HTMLInputElement | HTMLSelectElement>(`#${id}`)!;
    if (el instanceof HTMLSelectElement) {
      el.selectedIndex = Array.from(el.options).findIndex((o) => o.textContent?.trim() === value);
      el.dispatchEvent(new Event('change'));
    } else {
      el.value = value;
      el.dispatchEvent(new Event('input'));
    }
  }

  function fillValidOrder(): void {
    fill('customerName', ' Jane Smith ');
    fill('product', 'Widget');
    fill('quantity', '3');
    fill('unitPrice', '9.50');
    fill('region', 'EU');
  }

  async function submit(): Promise<void> {
    page.querySelector<HTMLButtonElement>('button[type=submit]')!.click();
    await fixture.whenStable();
  }

  it('shows no messages before the user does anything', () => {
    expect(page.querySelectorAll('.field-error').length).toBe(0);
  });

  it('does not send an invalid form, and shows every message', async () => {
    await submit();

    httpMock.expectNone('/api/v1/orders');
    const messages = Array.from(page.querySelectorAll('.field-error')).map((e) => e.textContent);
    expect(messages).toContain('Customer name is required.');
    expect(messages).toContain('Unit price is required.');
    expect(messages).toContain('Region is required.');
  });

  it('applies the same rules as order-service', async () => {
    fill('customerName', '   '); // only spaces
    fill('quantity', '2.5');
    fill('unitPrice', '9.999');
    await submit();

    const text = page.textContent;
    expect(text).toContain('Customer name is required.');
    expect(text).toContain('Quantity must be a whole number.');
    expect(text).toContain('Unit price can have at most 2 decimals.');
  });

  it('POSTs a valid order (trimmed) and goes back to the list', async () => {
    fillValidOrder();
    await submit();

    const req = httpMock.expectOne('/api/v1/orders');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ customerName: 'Jane Smith', product: 'Widget', quantity: 3, unitPrice: 9.5, region: 'EU' });
    expect(page.querySelector<HTMLButtonElement>('button[type=submit]')!.disabled).toBeTrue(); // saving

    req.flush(testOrder({ id: 42 }), { status: 201, statusText: 'Created' });
    await fixture.whenStable();
    expect(navigate).toHaveBeenCalledWith(['/orders']);
  });

  it('shows a 400 field message from order-service under that field', async () => {
    fillValidOrder();
    await submit();

    httpMock.expectOne('/api/v1/orders').flush(
      { title: 'Validation error', status: 400, errors: { product: 'size must be between 0 and 100' } },
      { status: 400, statusText: 'Bad Request' },
    );
    await fixture.whenStable();

    expect(page.querySelector('[role=alert]')?.textContent).toContain('Some fields are not valid (400)');
    expect(page.textContent).toContain('size must be between 0 and 100');
    expect(navigate).not.toHaveBeenCalled();
  });

  it('explains a 403 (e.g. a Reader, or a region you were not granted)', async () => {
    fillValidOrder();
    await submit();

    httpMock.expectOne('/api/v1/orders').flush({ title: 'Forbidden', status: 403 }, { status: 403, statusText: 'Forbidden' });
    await fixture.whenStable();

    const message = page.querySelector('[role=alert]')?.textContent ?? '';
    expect(message).toContain('Not allowed (403): creating needs a Writer or Admin role');
    expect(message).not.toContain('it needs a scope or role'); // the general sentence isn't repeated
    expect(page.querySelector<HTMLButtonElement>('button[type=submit]')!.disabled).toBeFalse(); // can try again
  });


  it('ignores a second click while the first order is still being sent (no double orders)', async () => {
    fillValidOrder();
    await submit();
    await submit(); // impatient user

    httpMock.expectOne('/api/v1/orders').flush(testOrder({ id: 7 }), { status: 201, statusText: 'Created' });
    await fixture.whenStable();
    expect(navigate).toHaveBeenCalledTimes(1);
  });

  it('Reset empties the form and clears the error message', async () => {
    fillValidOrder();
    await submit();
    httpMock.expectOne('/api/v1/orders').flush(null, { status: 403, statusText: 'Forbidden' });
    await fixture.whenStable();
    expect(page.querySelector('[role=alert]')).toBeTruthy();

    Array.from(page.querySelectorAll('button')).find((b) => b.textContent?.includes('Reset'))!.click();
    await fixture.whenStable();
    expect(page.querySelector<HTMLInputElement>('#customerName')!.value).toBe('');
    expect(page.querySelector('[role=alert]')).toBeNull();
  });
});
