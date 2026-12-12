import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ApiError, toApiError } from './api-error';
import { SystemErrors } from './system-errors';

/**
 * [error-flow 2] Converts every failed HTTP call into an ApiError (see api-error.ts), in one place, so pages don't
 * each translate statuses into sentences.
 *
 * Where it sits (app.config.ts): FIRST in the list, so on the way BACK it runs LAST:
 *     request:   errorInterceptor → loggingInterceptor → devTokenInterceptor → server
 *     response:  server → devTokenInterceptor → loggingInterceptor → errorInterceptor → the page
 * That way the logging interceptor still sees the original HttpErrorResponse (and logs its status), and the page
 * gets the converted ApiError.
 *
 * System errors (no answer, 5xx) on API calls are also reported to SystemErrors, which the banner under the header
 * shows. 4xx errors are not: they're about what the user did, and the page shows them in context.
 *
 * Created with `npx ng generate interceptor core/http/error`.
 */
export const errorInterceptor: HttpInterceptorFn = (req, next) => {
  const systemErrors = inject(SystemErrors);

  return next(req).pipe(
    catchError((err: unknown) => {
      // Only HTTP errors are converted; anything else (a bug in an interceptor) passes through unchanged.
      if (!(err instanceof HttpErrorResponse)) {
        return throwError(() => err);
      }
      const apiError: ApiError = toApiError(err);

      // [error-flow 3] The banner is for our API only: the health check has its own badge in the header.
      if (apiError.isSystemError && req.url.startsWith(environment.apiBaseUrl)) {
        systemErrors.report(apiError);
      }
      // throwError(() => x) = an Observable that fails with x: the page's error callback receives the ApiError.
      return throwError(() => apiError);
    }),
  );
};
