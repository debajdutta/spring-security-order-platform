import { TestBed } from '@angular/core/testing';
import { App } from './app';

describe('App', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
    }).compileComponents();
  });

  it('should create the app', () => {
    const fixture = TestBed.createComponent(App);
    const app = fixture.componentInstance;
    expect(app).toBeTruthy();
  });

  // Replaces the starter's "should render title" test: the welcome page and its <h1> are gone.
  it('renders the header with the app name', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector('app-header .brand')?.textContent).toContain('Orders UI');
  });

  it('shows the page chosen in the header', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const compiled = fixture.nativeElement as HTMLElement;

    compiled.querySelectorAll<HTMLButtonElement>('app-header button')[2].click(); // "Who am I"
    await fixture.whenStable();

    expect(compiled.querySelector('main')?.textContent).toContain('/me');
  });
});
