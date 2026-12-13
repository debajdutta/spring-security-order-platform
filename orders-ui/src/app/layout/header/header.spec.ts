import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { provideRouter } from '@angular/router';
import { AccountInfo } from '@azure/msal-browser';
import { Auth } from '../../core/auth/auth';

import { Header } from './header';

// Step 1.6 explains these tests in detail.
describe('Header', () => {
  let component: Header;
  let fixture: ComponentFixture<Header>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [Header],
      // routerLink needs the router; the badge's BackendHealth needs HttpClient (answered by HttpTestingController)
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    fixture = TestBed.createComponent(Header);
    component = fixture.componentInstance;
    fixture.componentRef.setInput('appName', 'Orders UI'); // what the parent would pass
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('shows the app name passed in by the parent', () => {
    const brand = (fixture.nativeElement as HTMLElement).querySelector('.brand');
    expect(brand?.textContent).toContain('Orders UI');
  });

  it('renders one real link (href) per menu entry', () => {
    const links = (fixture.nativeElement as HTMLElement).querySelectorAll('.nav a');
    const hrefs = Array.from(links).map((a) => a.getAttribute('href'));
    expect(hrefs).toEqual(['/orders', '/orders/new', '/me']);
  });

  it('shows the health status and checks again when the badge is clicked', async () => {
    const httpMock = TestBed.inject(HttpTestingController);
    const badge = (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>(
      '.status',
    )!;
    expect(badge.textContent).toContain('checking');

    badge.click(); // (click)="health.check()"
    httpMock.expectOne('/actuator/health').flush({ status: 'UP' });
    await fixture.whenStable();

    expect(badge.textContent).toContain('up');
    expect(badge.classList).toContain('up');
    httpMock.verify();
  });

  it('shows no sign-in link when Entra is not configured (no entra.json)', () => {
    expect((fixture.nativeElement as HTMLElement).querySelector('.user')).toBeNull();
  });
});

// Step 3.2: the header with a (fake) signed-in user.
describe('Header with sign-in', () => {
  it("shows the signed-in user's name, linking to /login", async () => {
    const account = signal<AccountInfo | null>({ name: 'Alice Test' } as AccountInfo);
    await TestBed.configureTestingModule({
      imports: [Header],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Auth, useValue: { configured: true, account } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(Header);
    fixture.componentRef.setInput('appName', 'Orders UI');
    await fixture.whenStable();

    const user = (fixture.nativeElement as HTMLElement).querySelector('.user');
    expect(user?.textContent).toContain('Alice Test');
    expect(user?.getAttribute('href')).toBe('/login');
  });
});
