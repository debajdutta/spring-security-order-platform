import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { DevToken } from './dev-token';
import { devTokenInterceptor } from './dev-token-interceptor';

describe('devTokenInterceptor', () => {
  let http: HttpClient;
  let httpMock: HttpTestingController;
  let devToken: DevToken;

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withInterceptors([devTokenInterceptor])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpClient);
    httpMock = TestBed.inject(HttpTestingController);
    devToken = TestBed.inject(DevToken);
  });

  afterEach(() => {
    httpMock.verify();
    sessionStorage.clear();
  });

  it('adds the Bearer token to API calls', () => {
    devToken.set('abc.def.ghi');
    http.get('/api/v1/me').subscribe();

    const req = httpMock.expectOne('/api/v1/me');
    expect(req.request.headers.get('Authorization')).toBe('Bearer abc.def.ghi');
    req.flush({});
  });

  it('never sends the token anywhere else (health check, other sites)', () => {
    devToken.set('abc.def.ghi');
    http.get('/actuator/health').subscribe();
    http.get('https://example.com/api/v1/me').subscribe();

    expect(httpMock.expectOne('/actuator/health').request.headers.has('Authorization')).toBeFalse();
    expect(httpMock.expectOne('https://example.com/api/v1/me').request.headers.has('Authorization')).toBeFalse();
  });

  it('sends API calls without a header when no token was pasted (order-service answers 401)', () => {
    http.get('/api/v1/me').subscribe({ error: () => undefined });
    const req = httpMock.expectOne('/api/v1/me');
    expect(req.request.headers.has('Authorization')).toBeFalse();
    req.flush(null, { status: 401, statusText: 'Unauthorized' });
  });
});
