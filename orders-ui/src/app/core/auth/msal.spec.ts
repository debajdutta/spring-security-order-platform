import {
  HTTP_INTERCEPTORS,
  HttpClient,
  provideHttpClient,
  withInterceptorsFromDi,
} from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import {
  MSAL_INTERCEPTOR_CONFIG,
  MsalBroadcastService,
  MsalInterceptor,
  MsalService,
} from '@azure/msal-angular';
import {
  AccountInfo,
  AuthenticationResult,
  InteractionStatus,
  InteractionType,
} from '@azure/msal-browser';
import { of } from 'rxjs';
import { EntraConfig } from './entra-config';
import { createGuardConfig, createInterceptorConfig } from './msal';

const config: EntraConfig = {
  tenantId: 'tenant',
  clientId: 'client',
  authority: 'https://login.microsoftonline.com/tenant',
  redirectUri: 'http://localhost:4200/redirect',
  postLogoutRedirectUri: 'http://localhost:4200/redirect',
  apiScopes: ['api://x/Orders.Read', 'api://x/Orders.Write'],
};

describe('MSAL settings', () => {
  it('guard: sign in with a redirect, asking for the order-service scopes', () => {
    const guard = createGuardConfig(config);
    expect(guard.interactionType).toBe(InteractionType.Redirect);
    expect(guard.authRequest).toEqual({ scopes: config.apiScopes });
    expect(guard.loginFailedRoute).toBe('/login');
  });

  it('interceptor: only /api/v1/* gets the order-service scopes, with strict matching', () => {
    const interceptor = createInterceptorConfig(config);
    expect([...interceptor.protectedResourceMap.entries()]).toEqual([
      ['/api/v1/*', config.apiScopes],
    ]);
    expect(interceptor.strictMatching).toBeTrue();
  });
});

/**
 * The REAL MsalInterceptor with our protectedResourceMap, and a fake MsalService that hands out a token.
 * Proves the map matches what HttpClient actually calls (relative URLs through the proxy).
 */
describe('MsalInterceptor with our protectedResourceMap', () => {
  let http: HttpClient;
  let httpMock: HttpTestingController;
  let msal: jasmine.SpyObj<MsalService>;

  beforeEach(() => {
    const account = { homeAccountId: 'h1' } as AccountInfo;
    const silentLogger = jasmine.createSpyObj('Logger', [
      'verbose',
      'info',
      'infoPii',
      'warning',
      'error',
    ]);
    msal = jasmine.createSpyObj<MsalService>('MsalService', ['acquireTokenSilent', 'getLogger'], {
      instance: {
        getActiveAccount: () => account,
        getAllAccounts: () => [account],
      } as unknown as MsalService['instance'],
    });
    msal.getLogger.and.returnValue(silentLogger);
    msal.acquireTokenSilent.and.returnValue(
      of({ accessToken: 'msal-token' } as AuthenticationResult),
    );

    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptorsFromDi()),
        provideHttpClientTesting(),
        { provide: MSAL_INTERCEPTOR_CONFIG, useValue: createInterceptorConfig(config) },
        { provide: HTTP_INTERCEPTORS, useClass: MsalInterceptor, multi: true },
        { provide: MsalService, useValue: msal },
        { provide: MsalBroadcastService, useValue: { inProgress$: of(InteractionStatus.None) } },
      ],
    });
    http = TestBed.inject(HttpClient);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('attaches the token to order-service calls, query string included', () => {
    http.get('/api/v1/orders', { params: { page: 0, size: 10 } }).subscribe();
    http.get('/api/v1/me').subscribe();

    const orders = httpMock.expectOne((r) => r.url === '/api/v1/orders');
    expect(orders.request.headers.get('Authorization')).toBe('Bearer msal-token');
    expect(httpMock.expectOne('/api/v1/me').request.headers.get('Authorization')).toBe(
      'Bearer msal-token',
    );
    expect(msal.acquireTokenSilent).toHaveBeenCalledWith(
      jasmine.objectContaining({ scopes: config.apiScopes }),
    );
  });

  it('never sends it anywhere else: health check, other sites, a look-alike path', () => {
    http.get('/actuator/health').subscribe();
    http.get('https://example.com/api/v1/orders').subscribe();
    http.get('/api/v10/orders').subscribe();

    for (const url of [
      '/actuator/health',
      'https://example.com/api/v1/orders',
      '/api/v10/orders',
    ]) {
      expect(httpMock.expectOne(url).request.headers.has('Authorization'))
        .withContext(url)
        .toBeFalse();
    }
    expect(msal.acquireTokenSilent).not.toHaveBeenCalled();
  });
});
