import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { environment } from '../../../environments/environment';
import { DevToken } from './dev-token';
import { ENTRA_CONFIG } from './entra-config';

/**
 * DEVELOPMENT ONLY: adds `Authorization: Bearer <pasted token>` to calls to our API.
 *
 * [me-flow 6] Where it sits: app.config.ts registers the interceptors in this order:
 *     loggingInterceptor  →  devTokenInterceptor  →  Angular's HTTP backend (the browser sends the request)
 * Every HttpClient request passes through each one; each decides what to pass on with next(...).
 *
 * Registered only when environment.production is false (ng serve). Step 3.3: when Entra is configured
 * (entra.json), it steps aside and MSAL's interceptor attaches the token, so the two can never both set the header.
 * Step 3.4 removes it.
 *
 * Created with `npx ng generate interceptor core/auth/dev-token`.
 */
export const devTokenInterceptor: HttpInterceptorFn = (req, next) => {
  // Step 3.3: signed in with Microsoft? Then MsalInterceptor (later in the chain) handles the token.
  if (inject(ENTRA_CONFIG)) {
    return next(req);
  }

  // inject() works here: Angular runs interceptors inside an injection context.
  // Same DevToken instance the Who am I page stored the token in, so token() returns the CURRENT value,
  // read at the moment this request goes out.
  const token = inject(DevToken).token();

  // Only our own API gets the token: URLs starting with /api/v1. Never /actuator/health, never another site.
  // Sending a token to the wrong place leaks it, so this is an ALLOW-list (one prefix), not a deny-list.
  if (!token || !req.url.startsWith(environment.apiBaseUrl)) {
    return next(req); // pass the request on unchanged
  }

  // Requests are immutable: clone() makes a copy with the extra header, and the copy continues down the chain.
  // After the last interceptor, Angular sends it; DevTools → Network → the request → Headers shows the header.
  return next(req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }));
};
