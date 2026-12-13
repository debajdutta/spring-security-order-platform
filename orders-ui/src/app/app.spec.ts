import { Location } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { RouterTestingHarness } from '@angular/router/testing';
import { App } from './app';
import { routes } from './app.routes';
import { Auth } from './core/auth/auth';
import { Logger } from './core/logging/logger';

describe('App', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      // the real route table; HttpClient answered by HttpTestingController (App checks health on start)
      providers: [
        provideRouter(routes),
        provideHttpClient(),
        provideHttpClientTesting(),
        // Step 3.4: the guarded pages need a signed-in user. A fake Auth ("configured", always signed in) stands in
        // for MSAL; signed-in-guard.spec.ts tests the guard itself.
        {
          provide: Auth,
          useValue: { configured: true, account: signal(null), start: () => undefined, isSignedIn: () => of(true) },
        },
      ],
    }).compileComponents();
  });

  it('should create the app', () => {
    const fixture = TestBed.createComponent(App);
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('renders the header with the app name', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector('app-header .brand')?.textContent).toContain('Orders UI');
  });

  // RouterTestingHarness navigates like a user typing a URL and waits until the (lazy) page has rendered.
  it('shows the New order page and highlights its link at /orders/new', async () => {
    const harness = await RouterTestingHarness.create();
    const fixture = TestBed.createComponent(App);
    await harness.navigateByUrl('/orders/new');
    await fixture.whenStable();
    const compiled = fixture.nativeElement as HTMLElement;

    expect(compiled.querySelector('main h2')?.textContent).toBe('New order');
    expect(compiled.querySelector('.nav a.active')?.textContent?.trim()).toBe('New order');
  });

  it('redirects the root URL to /orders', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/');
    expect(TestBed.inject(Location).path()).toBe('/orders');
  });

  it('shows "Page not found" for an unknown URL', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/nonsense');
    expect(harness.routeNativeElement?.textContent).toContain('Page not found');
  });

  it('logs "Started" once when the app starts', () => {
    // Replace the real Logger with a spy object: the component gets it through DI and never knows the difference.
    const logger = jasmine.createSpyObj<Logger>('Logger', ['debug', 'info', 'warn', 'error']);
    TestBed.overrideProvider(Logger, { useValue: logger });

    const fixture = TestBed.createComponent(App);
    fixture.detectChanges(); // first change detection runs ngOnInit

    // Step 3.2: Auth.start() logs too (sign-in not configured in tests), so check "Started" appears exactly once.
    const started = logger.info.calls
      .allArgs()
      .filter(([scope, message]) => scope === 'app' && message === 'Started');
    expect(started.length).toBe(1);
  });

  it('checks order-service health on start and shows "up" in the header', async () => {
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges(); // ngOnInit -> health.check() -> GET /actuator/health

    TestBed.inject(HttpTestingController).expectOne('/actuator/health').flush({ status: 'UP' });
    await fixture.whenStable();

    expect((fixture.nativeElement as HTMLElement).querySelector('.status')?.textContent).toContain(
      'up',
    );
  });
});

/** Step 4: the real route table with a signed-out user: protected pages go to /login, remembering the page. */
describe('App routes, signed out', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: Auth,
          // The /login page renders too, so the fake needs what its template reads.
          useValue: {
            configured: true,
            account: signal(null),
            lastError: signal(null),
            idTokenClaims: signal(null),
            isSignedIn: () => of(false),
          },
        },
      ],
    });
  });

  for (const page of ['/orders', '/orders/new', '/me']) {
    it(`${page} → /login?returnUrl=${page}`, async () => {
      const harness = await RouterTestingHarness.create();
      await harness.navigateByUrl(page);
      expect(TestBed.inject(Location).path()).toBe(`/login?returnUrl=${encodeURIComponent(page)}`);
    });
  }

  it('/login itself opens without signing in', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/login');
    expect(TestBed.inject(Location).path()).toBe('/login');
  });
});
