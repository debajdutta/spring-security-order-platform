import { HttpInterceptorFn, provideHttpClient, withInterceptors } from '@angular/common/http';
import { ApplicationConfig, ErrorHandler, provideBrowserGlobalErrorListeners } from '@angular/core';
import { TitleStrategy, provideRouter } from '@angular/router';

import { environment } from '../environments/environment';
import { routes } from './app.routes';
import { devTokenInterceptor } from './core/auth/dev-token-interceptor';
import { AppErrorHandler } from './core/errors/app-error-handler';
import { errorInterceptor } from './core/http/error-interceptor';
import { loggingInterceptor } from './core/http/logging-interceptor';
import { LOG_LEVEL } from './core/logging/logger';
import { AppTitleStrategy } from './core/routing/app-title-strategy';

/**
 * [me-flow 6] The HTTP interceptor chain. Every HttpClient request passes through these IN THIS ORDER on the way
 * out, and the response comes back through them in REVERSE order:
 *
 *   request:   errorInterceptor → loggingInterceptor → devTokenInterceptor → browser sends it → proxy → order-service
 *   response:  order-service → proxy → devTokenInterceptor → loggingInterceptor → errorInterceptor → the subscriber
 *
 * errorInterceptor is first so it runs LAST on the way back ([error-flow 2]): logging still sees the original
 * HttpErrorResponse with its status, and the page receives the converted ApiError.
 * loggingInterceptor never reads headers, so it can't log the token that devTokenInterceptor adds after it.
 *
 * The dev-token interceptor is only included in development builds (ng serve). environment.production is a
 * build-time constant, so a production build doesn't even contain it. Step 3 replaces it with MSAL's interceptor.
 */
const interceptors: HttpInterceptorFn[] = environment.production
  ? [errorInterceptor, loggingInterceptor]
  : [errorInterceptor, loggingInterceptor, devTokenInterceptor];

/**
 * Application-wide providers: the root injector's configuration (what used to be AppModule's `providers`).
 * Services marked `providedIn: 'root'` (Logger, MeApi, DevToken...) don't need to be listed; values without a
 * class, framework features and replacements do.
 */
export const appConfig: ApplicationConfig = {
  providers: [
    // [bug-flow 2] Forwards the browser's uncaught errors and unhandled Promise rejections to the ErrorHandler.
    provideBrowserGlobalErrorListeners(),
    // Replace Angular's default ErrorHandler (console.error only) with ours: log + banner (step 2.5).
    { provide: ErrorHandler, useClass: AppErrorHandler },
    provideRouter(routes),
    // Replace the router's default TitleStrategy with ours: tab titles "<page> | Orders UI" + a log line per page.
    { provide: TitleStrategy, useClass: AppTitleStrategy },
    // HttpClient for the whole app, with the interceptor chain above.
    provideHttpClient(withInterceptors(interceptors)),
    // The level comes from the environment file: 'debug' for ng serve, 'info' for a production build.
    { provide: LOG_LEVEL, useValue: environment.logLevel },
  ],
};
