import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { BackendHealth } from './backend-health';

describe('BackendHealth', () => {
  let service: BackendHealth;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      // The real HttpClient, but requests go to HttpTestingController instead of the network.
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(BackendHealth);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify()); // fails if a request was sent that the test didn't handle

  it('starts as "checking"', () => {
    expect(service.status()).toBe('checking');
  });

  it('is "up" when order-service answers {"status": "UP"}', () => {
    service.check();

    const req = httpMock.expectOne('/actuator/health'); // exactly one request to this URL
    expect(req.request.method).toBe('GET');
    req.flush({ status: 'UP' }); // answer it

    expect(service.status()).toBe('up');
  });

  it('is "down" when order-service reports DOWN', () => {
    service.check();
    httpMock.expectOne('/actuator/health').flush({ status: 'DOWN' });
    expect(service.status()).toBe('down');
  });

  it('is "down" when the call fails, e.g. the proxy answers 500 because order-service is stopped', () => {
    service.check();
    httpMock.expectOne('/actuator/health').flush('proxy error', { status: 500, statusText: 'Internal Server Error' });
    expect(service.status()).toBe('down');
  });
});
