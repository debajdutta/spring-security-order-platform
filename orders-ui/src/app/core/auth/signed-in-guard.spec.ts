import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, RouterStateSnapshot } from '@angular/router';
import { MsalGuard } from '@azure/msal-angular';
import { Observable, of } from 'rxjs';
import { Auth } from './auth';
import { signedInGuard } from './signed-in-guard';

describe('signedInGuard', () => {
  const route = {} as ActivatedRouteSnapshot;
  const state = { url: '/orders' } as RouterStateSnapshot;

  /** A guard is a function that needs an injection context: TestBed provides one. */
  const run = () => TestBed.runInInjectionContext(() => signedInGuard(route, state));

  it('lets everyone in when Entra is not configured (dev-token mode)', () => {
    TestBed.configureTestingModule({
      providers: [{ provide: Auth, useValue: { configured: false } }],
    });
    expect(run()).toBeTrue();
  });

  it('asks MsalGuard when Entra is configured, for the URL the user wanted', () => {
    const msalGuard = jasmine.createSpyObj<MsalGuard>('MsalGuard', ['canActivate']);
    msalGuard.canActivate.and.returnValue(of(true));
    TestBed.configureTestingModule({
      providers: [
        { provide: Auth, useValue: { configured: true } },
        { provide: MsalGuard, useValue: msalGuard },
      ],
    });

    let allowed: unknown;
    (run() as Observable<unknown>).subscribe((result) => (allowed = result));
    expect(msalGuard.canActivate).toHaveBeenCalledWith(route, state);
    expect(allowed).toBeTrue();
  });
});
