import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { MeApi } from './me-api';
import { Me } from './me.model';

describe('MeApi', () => {
  it('GETs /api/v1/me and returns the typed body', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const httpMock = TestBed.inject(HttpTestingController);
    const body: Me = {
      user: 'entra:123',
      issuer: 'entra',
      roles: ['WRITER'],
      scopes: ['orders.read', 'orders.write'],
      regions: ['EU'],
      unrestricted: false,
    };

    let received: Me | undefined;
    TestBed.inject(MeApi).get().subscribe((me) => (received = me));

    const req = httpMock.expectOne('/api/v1/me');
    expect(req.request.method).toBe('GET');
    req.flush(body);

    expect(received).toEqual(body); // toEqual: same content (toBe would need the same object)
    httpMock.verify();
  });
});
