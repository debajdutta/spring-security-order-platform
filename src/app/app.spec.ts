import { Location } from '@angular/common';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { App } from './app';
import { routes } from './app.routes';

describe('App', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter(routes)], // the real route table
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
});
