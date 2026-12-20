import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { Logger } from '../logging/logger';
import { loggingInterceptor } from './logging-interceptor';

describe('loggingInterceptor', () => {
  let http: HttpClient;
  let httpMock: HttpTestingController;
  let logger: jasmine.SpyObj<Logger>;

  beforeEach(() => {
    // A spy object replaces the real Logger: we check what would be logged, nothing is printed.
    logger = jasmine.createSpyObj<Logger>('Logger', ['debug', 'info', 'warn', 'error']);
    TestBed.configureTestingModule({
      providers: [
        // The interceptor is registered exactly as in app.config.ts; HttpTestingController plays the backend.
        provideHttpClient(withInterceptors([loggingInterceptor])),
        provideHttpClientTesting(),
        { provide: Logger, useValue: logger },
      ],
    });
    http = TestBed.inject(HttpClient);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('logs a successful call at INFO with status and duration', () => {
    http.get('/api/v1/orders').subscribe();
    httpMock.expectOne('/api/v1/orders').flush([]);

    expect(logger.debug).toHaveBeenCalledWith('http', 'GET /api/v1/orders ...');
    expect(logger.info).toHaveBeenCalledWith('http', jasmine.stringMatching(/^GET \/api\/v1\/orders -> 200 \(\d+ ms\)$/));
  });

  it('logs an error status at WARN', () => {
    http.post('/api/v1/orders', {}).subscribe({ error: () => undefined });
    httpMock.expectOne('/api/v1/orders').flush(null, { status: 403, statusText: 'Forbidden' });

    expect(logger.warn).toHaveBeenCalledWith('http', jasmine.stringMatching(/^POST \/api\/v1\/orders -> 403/));
  });

  it('logs a call the caller cancelled', () => {
    const subscription = http.get('/api/v1/orders/search').subscribe();
    const req = httpMock.expectOne('/api/v1/orders/search');
    subscription.unsubscribe(); // what switchMap does to an older request

    expect(req.cancelled).toBeTrue();
    expect(logger.debug).toHaveBeenCalledWith('http', jasmine.stringMatching(/-> cancelled/));
  });

  it('logs the path only, never query parameters (they can carry what the user typed)', () => {
    http.get('/api/v1/orders', { params: { page: 0, customer: 'Jane' } }).subscribe();
    httpMock.expectOne((r) => r.url === '/api/v1/orders').flush([]);
    http.get('/api/v1/orders/search?customer=Jane#top').subscribe();
    httpMock.expectOne((r) => r.url.startsWith('/api/v1/orders/search')).flush([]);

    expect(logger.info).toHaveBeenCalledWith('http', jasmine.stringMatching(/^GET \/api\/v1\/orders -> 200/));
    expect(logger.info).toHaveBeenCalledWith('http', jasmine.stringMatching(/^GET \/api\/v1\/orders\/search -> 200/));
    const everything = JSON.stringify([logger.debug.calls.allArgs(), logger.info.calls.allArgs()]);
    expect(everything).not.toContain('Jane');
    expect(everything).not.toContain('page=');
  });

  it('never logs headers (they will carry the token)', () => {
    http.get('/api/v1/me', { headers: { Authorization: 'Bearer secret-token' } }).subscribe();
    httpMock.expectOne('/api/v1/me').flush({});

    const everything = JSON.stringify([logger.debug.calls.allArgs(), logger.info.calls.allArgs()]);
    expect(everything).not.toContain('secret-token');
  });
});
