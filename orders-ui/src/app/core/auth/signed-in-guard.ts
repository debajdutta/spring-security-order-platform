import { inject } from '@angular/core';
import { CanActivateFn } from '@angular/router';
import { MsalGuard } from '@azure/msal-angular';
import { Auth } from './auth';

/**
 * [api-flow 1] Step 3.3: pages that call order-service need a signed-in user.
 *
 * A functional guard (Angular 15+): a plain function the router calls before activating the route. It returns
 * true (go on), false (stay), a UrlTree (go elsewhere), or an Observable/Promise of one of those.
 * Older apps: a class implementing CanActivate, listed as canActivate: [AuthGuard].
 *
 * Two modes:
 *  - no entra.json (MSAL not provided): let everyone in; the pages use the pasted dev token as before;
 *  - with Entra: delegate to MsalGuard. It waits until MSAL has finished starting (and any redirect has been
 *    handled), then: account in the cache → true; none → loginRedirect, back to this URL afterwards.
 *    Waiting matters: after a page reload our Auth.account() signal is still empty for a moment, so checking it
 *    here would send signed-in users to Microsoft again.
 *
 * The guard is UX, not security: anyone can change JavaScript in their browser. order-service checks every token.
 */
export const signedInGuard: CanActivateFn = (route, state) => {
  if (!inject(Auth).configured) {
    return true;
  }
  return inject(MsalGuard).canActivate(route, state);
};
