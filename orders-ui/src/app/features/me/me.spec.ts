import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { fakeJwt } from '../../../testing/fake-jwt';
import { Auth } from '../../core/auth/auth';
import { DevToken } from '../../core/auth/dev-token';
import { devTokenInterceptor } from '../../core/auth/dev-token-interceptor';
import { errorInterceptor } from '../../core/http/error-interceptor';
import { Me } from './me';

describe('Me (Who am I page)', () => {
  let fixture: ComponentFixture<Me>;
  let httpMock: HttpTestingController;
  let page: HTMLElement;

  const token = fakeJwt({
    preferred_username: 'penn@example.com',
    exp: Math.floor(Date.now() / 1000) + 3600,
  });

  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [Me],
      providers: [
        provideHttpClient(withInterceptors([errorInterceptor, devTokenInterceptor])),
        provideHttpClientTesting(),
      ],
    }).compileComponents();
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
    sessionStorage.clear();
  });

  async function render(): Promise<void> {
    fixture = TestBed.createComponent(Me);
    await fixture.whenStable();
    page = fixture.nativeElement as HTMLElement;
  }

  it('asks for a token when none was pasted, and calls nothing', async () => {
    await render();
    expect(page.querySelector('textarea')).toBeTruthy();
    httpMock.expectNone('/api/v1/me');
  });

  it('pasting a token calls /me with it and shows the answer', async () => {
    await render();
    const textarea = page.querySelector('textarea')!;
    textarea.value = token;
    page.querySelector<HTMLButtonElement>('section button')!.click(); // "Use token"

    const req = httpMock.expectOne('/api/v1/me');
    expect(req.request.headers.get('Authorization')).toBe(`Bearer ${token}`);
    req.flush({
      user: 'entra:123',
      issuer: 'entra',
      roles: ['WRITER'],
      scopes: ['orders.read'],
      regions: ['EU'],
      unrestricted: false,
    });
    await fixture.whenStable();

    expect(page.textContent).toContain('penn@example.com');
    expect(page.querySelector('code')?.textContent).toBe('entra:123');
    expect(page.querySelector('.pill')?.textContent).toBe('EU');
  });

  it('explains a 401 in words', async () => {
    TestBed.inject(DevToken).set(token); // a token is already stored: the page loads straight away
    await render();

    httpMock.expectOne('/api/v1/me').flush(null, { status: 401, statusText: 'Unauthorized' });
    await fixture.whenStable();

    expect(page.querySelector('[role=alert]')?.textContent).toContain('401');
  });

  it('says when a user has no regions yet', async () => {
    TestBed.inject(DevToken).set(token);
    await render();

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

  it('with Microsoft sign-in (step 3.3): no paste box, calls /me straight away', async () => {
    // beforeEach already built the test module; start a new one where Auth says "configured".
    TestBed.resetTestingModule();
    await TestBed.configureTestingModule({
      imports: [Me],
      providers: [
        provideHttpClient(withInterceptors([errorInterceptor])),
        provideHttpClientTesting(),
        { provide: Auth, useValue: { configured: true } },
      ],
    }).compileComponents();
    httpMock = TestBed.inject(HttpTestingController);
    await render();

    expect(page.querySelector('textarea')).toBeNull();
    expect(page.textContent).toContain('Signed in with Microsoft');
    httpMock.expectOne('/api/v1/me').flush({
      user: 'entra:abc',
      issuer: 'entra',
      roles: ['WRITER'],
      scopes: [],
      regions: ['US'],
      unrestricted: false,
    });
    await fixture.whenStable();
    expect(page.textContent).toContain('entra:abc');
  });
});
