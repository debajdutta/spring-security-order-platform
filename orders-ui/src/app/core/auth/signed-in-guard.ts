import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { map } from 'rxjs';
import { Auth } from './auth';

/**
 * [api-flow 1] Pages that call order-service need a signed-in user.
 *
 * A functional guard (Angular 15+): a plain function the router calls before activating the route. It returns
 * true (go on), false (stay), a UrlTree (go elsewhere), or an Observable/Promise of one of those.
 * Older apps: a class implementing CanActivate, listed as canActivate: [AuthGuard].
 *
 * Step 3.4, "login page first": not signed in → /login?returnUrl=<this page>. The user chooses how to sign in
 * there (today one button; step 3b adds the platform's auth-server as a second one), and after signing in lands
 * back on the page they wanted. In 3.3 this guard used MsalGuard, which went straight to Microsoft.
 *
 *  - no entra.json: nobody can sign in → /login, which explains the setup;
 *  - otherwise: Auth.isSignedIn() waits for MSAL to start (so a reload doesn't bounce you), then true or /login.
 *
 * The guard is UX, not security: anyone can change JavaScript in their browser. order-service checks every token.
 */
export const signedInGuard: CanActivateFn = (_route, state) => {
  const auth = inject(Auth);
  const router = inject(Router);
  // A UrlTree instead of true/false: "don't open this page, open /login instead"; the router cancels this
  // navigation and starts the new one.
  const toLogin = () => router.createUrlTree(['/login'], { queryParams: { returnUrl: state.url } });

  if (!auth.configured) {
    return router.parseUrl('/login');
  }
  return auth.isSignedIn().pipe(map((signedIn) => signedIn || toLogin()));
};
