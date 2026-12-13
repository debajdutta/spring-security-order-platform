import {
  HttpInterceptorFn,
  provideHttpClient,
  withInterceptors,
  withInterceptorsFromDi,
} from '@angular/common/http';
import { ApplicationConfig, ErrorHandler, provideBrowserGlobalErrorListeners } from '@angular/core';
import { TitleStrategy, provideRouter, withComponentInputBinding } from '@angular/router';

import { environment } from '../environments/environment';
import { routes } from './app.routes';
import { ENTRA_CONFIG, EntraConfig } from './core/auth/entra-config';
import { provideMsal } from './core/auth/msal';
import { AppErrorHandler } from './core/errors/app-error-handler';
import { errorInterceptor } from './core/http/error-interceptor';
import { loggingInterceptor } from './core/http/logging-interceptor';
import { LOG_LEVEL } from './core/logging/logger';
import { AppTitleStrategy } from './core/routing/app-title-strategy';

/**
 * [me-flow 4] [api-flow 4] The HTTP interceptor chain. Every HttpClient request passes through these IN THIS ORDER
 * on the way out, and the response comes back through them in REVERSE order:
 *
 *   request:   errorInterceptor → loggingInterceptor → MsalInterceptor → browser sends it → proxy → order-service
 *   response:  order-service → proxy → MsalInterceptor → loggingInterceptor → errorInterceptor → the subscriber
 *
 * errorInterceptor is first so it runs LAST on the way back ([error-flow 2]): logging still sees the original
 * HttpErrorResponse with its status, and the page receives the converted ApiError.
 * loggingInterceptor runs before MsalInterceptor adds the Authorization header, so it can't log the token.
 *
 * MsalInterceptor is a CLASS interceptor (registered by provideMsal() as HTTP_INTERCEPTORS); withInterceptorsFromDi()
 * below lets HttpClient run it, after the functional interceptors listed here (features run in the order listed).
 * Step 3.4 removed the step-2 devTokenInterceptor.
 */
const interceptors: HttpInterceptorFn[] = [errorInterceptor, loggingInterceptor];

/**
 * Application-wide providers: the root injector's configuration (what used to be AppModule's `providers`).
 * Services marked `providedIn: 'root'` (Logger, MeApi, Auth...) don't need to be listed; values without a
 * class, framework features and replacements do.
 *
 * Step 3.2: a function instead of a constant, because the providers depend on entra.json, which main.ts loads
 * before Angular starts ([login-flow 2]). With no entra.json, MSAL isn't provided at all.
 */
export function createAppConfig(entra: EntraConfig | null): ApplicationConfig {
  return {
    providers: [
      // [bug-flow 2] Forwards the browser's uncaught errors and unhandled Promise rejections to the ErrorHandler.
      provideBrowserGlobalErrorListeners(),
      // Replace Angular's default ErrorHandler (console.error only) with ours: log + banner (step 2.5).
      { provide: ErrorHandler, useClass: AppErrorHandler },
      // withComponentInputBinding (Angular 16+): route and query parameters arrive in the page's input()s, e.g.
      // /login?returnUrl=/orders sets Login's returnUrl input (step 3.4). Older: ActivatedRoute.queryParamMap.
      provideRouter(routes, withComponentInputBinding()),
      // Replace the router's default TitleStrategy with ours: tab titles "<page> | Orders UI" + a log line per page.
      { provide: TitleStrategy, useClass: AppTitleStrategy },
      // HttpClient for the whole app, with the interceptor chain above. withInterceptorsFromDi() adds class
      // interceptors registered as HTTP_INTERCEPTORS (MSAL's, only when provideMsal() below is used).
      provideHttpClient(withInterceptors(interceptors), withInterceptorsFromDi()),
      // The level comes from the environment file: 'debug' for ng serve, 'info' for a production build.
      { provide: LOG_LEVEL, useValue: environment.logLevel },
      // Step 3.2: the Entra settings (or null), and MSAL's providers only when there are settings.
      { provide: ENTRA_CONFIG, useValue: entra },
      ...(entra ? provideMsal(entra) : []),
    ],
  };
}
