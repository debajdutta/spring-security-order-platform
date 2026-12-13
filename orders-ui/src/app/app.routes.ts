import { Routes } from '@angular/router';
import { signedInGuard } from './core/auth/signed-in-guard';
import { Redirect } from './features/redirect/redirect';

/**
 * The route table: which component appears in <router-outlet> for which URL.
 *
 * - The router takes the FIRST route that matches, so the '**' wildcard must be last.
 * - loadComponent = lazy loading: the page's code is a separate file (a "chunk"), downloaded the first time the
 *   page is opened. `ng build` lists these as "Lazy chunk files".
 * - title sets the browser tab title when the route is active.
 * - Step 3.2 adds 'login' and 'redirect' (MSAL's redirect bridge).
 * - Step 3.3: canActivate: [signedInGuard] on the pages that call order-service ([api-flow 1]). Not on login,
 *   redirect or not-found: those must open without signing in.
 */
export const routes: Routes = [
  // '' is the root URL. pathMatch 'full' means "only when the whole URL is empty", otherwise every URL would match ''.
  { path: '', pathMatch: 'full', redirectTo: 'orders' },
  {
    path: 'orders',
    canActivate: [signedInGuard],
    title: 'Orders',
    loadComponent: () => import('./features/orders/order-list/order-list').then((m) => m.OrderList),
  },
  {
    path: 'orders/new',
    canActivate: [signedInGuard],
    title: 'New order',
    loadComponent: () =>
      import('./features/orders/order-create/order-create').then((m) => m.OrderCreate),
  },
  {
    path: 'me',
    canActivate: [signedInGuard],
    title: 'Who am I',
    loadComponent: () => import('./features/me/me').then((m) => m.Me),
  },
  {
    path: 'login',
    title: 'Sign in',
    loadComponent: () => import('./features/login/login').then((m) => m.Login),
  },
  // Not lazy: the bridge should run at once, without downloading a chunk first. Never put a guard on it.
  { path: 'redirect', title: 'Signing in', component: Redirect },
  {
    path: '**',
    title: 'Page not found',
    loadComponent: () => import('./features/not-found/not-found').then((m) => m.NotFound),
  },
];
