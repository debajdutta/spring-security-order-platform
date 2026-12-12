import { Routes } from '@angular/router';

/**
 * The route table: which component appears in <router-outlet> for which URL.
 *
 * - The router takes the FIRST route that matches, so the '**' wildcard must be last.
 * - loadComponent = lazy loading: the page's code is a separate file (a "chunk"), downloaded the first time the
 *   page is opened. `ng build` lists these as "Lazy chunk files".
 * - title sets the browser tab title when the route is active.
 * - Step 3 adds `canActivate: [MsalGuard]` here to pages that need a signed-in user.
 */
export const routes: Routes = [
  // '' is the root URL. pathMatch 'full' means "only when the whole URL is empty", otherwise every URL would match ''.
  { path: '', pathMatch: 'full', redirectTo: 'orders' },
  {
    path: 'orders',
    title: 'Orders',
    loadComponent: () => import('./features/orders/order-list/order-list').then((m) => m.OrderList),
  },
  {
    path: 'orders/new',
    title: 'New order',
    loadComponent: () => import('./features/orders/order-create/order-create').then((m) => m.OrderCreate),
  },
  {
    path: 'me',
    title: 'Who am I',
    loadComponent: () => import('./features/me/me').then((m) => m.Me),
  },
  {
    path: '**',
    title: 'Page not found',
    loadComponent: () => import('./features/not-found/not-found').then((m) => m.NotFound),
  },
];
