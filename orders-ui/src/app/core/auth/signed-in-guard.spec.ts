import { TestBed } from '@angular/core/testing';
import {
  ActivatedRouteSnapshot,
  Router,
  RouterStateSnapshot,
  UrlTree,
  provideRouter,
} from '@angular/router';
import { Observable, of } from 'rxjs';
import { Auth } from './auth';
import { signedInGuard } from './signed-in-guard';

describe('signedInGuard (login page first)', () => {
  const route = {} as ActivatedRouteSnapshot;
  const state = { url: '/orders/new' } as RouterStateSnapshot;

  /** A guard is a function that needs an injection context: TestBed provides one. */
  const run = () => TestBed.runInInjectionContext(() => signedInGuard(route, state));
  const setup = (auth: object) =>
    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: Auth, useValue: auth }],
    });
  const asUrl = (tree: unknown) => TestBed.inject(Router).serializeUrl(tree as UrlTree);

  /** Runs the guard and returns what its Observable emitted. */
  function result(): unknown {
    let value: unknown;
    (run() as Observable<unknown>).subscribe((v) => (value = v));
    return value;
  }

  it('lets a signed-in user in', () => {
    setup({ configured: true, isSignedIn: () => of(true) });
    expect(result()).toBeTrue();
  });

  it('sends a signed-out user to /login, remembering the page they wanted', () => {
    setup({ configured: true, isSignedIn: () => of(false) });
    expect(asUrl(result())).toBe('/login?returnUrl=%2Forders%2Fnew');
  });

  it('sends everyone to /login when Entra is not configured (nobody can sign in)', () => {
    setup({ configured: false });
    expect(asUrl(run())).toBe('/login');
  });
});
