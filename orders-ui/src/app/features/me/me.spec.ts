import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { errorInterceptor } from '../../core/http/error-interceptor';
import { Me } from './me';

/**
 * Who am I. The token isn't this page's business any more (MsalInterceptor adds it; msal.spec.ts tests that),
 * so these tests only check what the page does with order-service's answer.
 */
describe('Me (Who am I page)', () => {
  let fixture: ComponentFixture<Me>;
  let httpMock: HttpTestingController;
  let page: HTMLElement;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [Me],
      providers: [
        provideRouter([]), // the page links to /login
        provideHttpClient(withInterceptors([errorInterceptor])),
        provideHttpClientTesting(),
      ],
    }).compileComponents();
    httpMock = TestBed.inject(HttpTestingController);

    fixture = TestBed.createComponent(Me);
    await fixture.whenStable(); // ngOnInit has run: the /me request is waiting in HttpTestingController
    page = fixture.nativeElement as HTMLElement;
  });

  afterEach(() => httpMock.verify());

  it('calls /me as soon as it opens and shows the answer', async () => {
    httpMock.expectOne('/api/v1/me').flush({
      user: 'entra:123',
      issuer: 'entra',
      roles: ['WRITER'],
      scopes: ['orders.read'],
      regions: ['EU'],
      unrestricted: false,
    });
    await fixture.whenStable();

    expect(page.querySelector('code')?.textContent).toBe('entra:123');
    expect(page.querySelector('.pill')?.textContent).toBe('EU');
    expect(page.querySelector('textarea')).toBeNull(); // the step-2 paste box is gone
  });

  it('Reload calls /me again', async () => {
    httpMock
      .expectOne('/api/v1/me')
      .flush({
        user: 'u',
        issuer: 'entra',
        roles: [],
        scopes: [],
        regions: [],
        unrestricted: true,
      });
    page.querySelector<HTMLButtonElement>('section button')!.click();
    httpMock
      .expectOne('/api/v1/me')
      .flush({
        user: 'u',
        issuer: 'entra',
        roles: [],
        scopes: [],
        regions: [],
        unrestricted: true,
      });
    await fixture.whenStable();
    expect(page.textContent).toContain('all (admin)');
  });

  it('explains a 401 and says to sign in again', async () => {
    httpMock.expectOne('/api/v1/me').flush(null, { status: 401, statusText: 'Unauthorized' });
    await fixture.whenStable();

    const alert = page.querySelector('[role=alert]')?.textContent;
    expect(alert).toContain('401');
    expect(alert).toContain('sign in again');
  });

  it('says when a user has no regions yet', async () => {
    httpMock.expectOne('/api/v1/me').flush({
      user: 'entra:9',
      issuer: 'entra',
      roles: ['READER'],
      scopes: ['orders.read'],
      regions: [],
      unrestricted: false,
    });
    await fixture.whenStable();

    expect(page.textContent).toContain('none yet');
  });
});
