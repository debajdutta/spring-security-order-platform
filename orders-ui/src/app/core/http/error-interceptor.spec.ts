import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { throwError } from 'rxjs';

import { ApiError } from './api-error';
import { errorInterceptor } from './error-interceptor';
import { SystemErrors } from './system-errors';

describe('errorInterceptor', () => {
  let http: HttpClient;
  let httpMock: HttpTestingController;
  let systemErrors: SystemErrors;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withInterceptors([errorInterceptor])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpClient);
    httpMock = TestBed.inject(HttpTestingController);
    systemErrors = TestBed.inject(SystemErrors);
  });

  afterEach(() => httpMock.verify());

  /** Makes a call, fails it with the given status, returns what the subscriber's error callback received. */
  function failWith(url: string, status: number, body: object | string | null = null): unknown {
    let received: unknown;
    http.get(url).subscribe({ error: (e: unknown) => (received = e) });
    httpMock.expectOne(url).flush(body, { status, statusText: 'x' });
    return received;
  }

  it('hands the subscriber an ApiError instead of an HttpErrorResponse', () => {
    const e = failWith('/api/v1/orders/7', 404, { detail: 'Order with id 7 not found' });
    expect(e).toBeInstanceOf(ApiError);
    expect((e as ApiError).message).toBe('Not found (404): Order with id 7 not found');
  });

  it('reports system errors on API calls to the banner', () => {
    failWith('/api/v1/orders', 500);
    expect(systemErrors.latest()).toEqual(jasmine.objectContaining({ kind: 'api', status: 500 }));
  });

  it('does not report 4xx (the page shows those in context)', () => {
    failWith('/api/v1/orders', 403);
    expect(systemErrors.latest()).toBeNull();
  });

  it('does not report the health check (the header badge covers it)', () => {
    failWith('/actuator/health', 500);
    expect(systemErrors.latest()).toBeNull();
  });

  it('leaves successful calls alone', () => {
    let body: unknown;
    http.get('/api/v1/me').subscribe((b) => (body = b));
    httpMock.expectOne('/api/v1/me').flush({ user: 'x' });
    expect(body).toEqual({ user: 'x' });
  });
});

/** Step 4: errors that aren't HTTP errors (e.g. a bug in a later interceptor) must pass through unchanged. */
describe('errorInterceptor with a non-HTTP error', () => {
  it('passes it on as it is, and does not report it to the banner', () => {
    const bug = new TypeError('bug in an interceptor');
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withInterceptors([errorInterceptor, () => throwError(() => bug)]))],
    });
    const systemErrors = TestBed.inject(SystemErrors);

    let received: unknown;
    TestBed.inject(HttpClient)
      .get('/api/v1/orders')
      .subscribe({ error: (e: unknown) => (received = e) });

    expect(received).toBe(bug);
    expect(systemErrors.latest()).toBeNull();
  });
});
