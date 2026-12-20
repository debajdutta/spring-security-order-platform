import { HttpErrorResponse, HttpEventType, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { finalize, tap } from 'rxjs';
import { Logger } from '../logging/logger';

/**
 * Logs every HTTP call made with HttpClient: one DEBUG line when it starts, one line when it ends with method,
 * URL, status and duration (INFO for success, WARN for an error status or a network failure).
 *
 * Created with `npx ng generate interceptor core/http/logging`. A functional interceptor (Angular 15+): a plain
 * function that gets the request and `next`, the rest of the chain (more interceptors, then the real backend).
 * Registered in app.config.ts with provideHttpClient(withInterceptors([loggingInterceptor])).
 *
 * Only the method and the URL's PATH are logged, never headers, bodies or query parameters: from step 3 the
 * Authorization header carries a token, bodies can contain customer data, and query parameters are what the user
 * typed or picked. Today they are only page/size/sort/status, but a search filter (e.g. a customer's name) would
 * land in the log the day someone adds one. So a call shows as `GET /api/v1/orders -> 200 (35 ms)`, never
 * `GET /api/v1/orders?page=0&size=20&...`. The order-service access log follows the same rule (path, not URL).
 */
export const loggingInterceptor: HttpInterceptorFn = (req, next) => {
  // inject() works here because Angular runs interceptors in an injection context.
  const logger = inject(Logger);
  const started = performance.now();
  const elapsed = () => Math.round(performance.now() - started);
  // req.url excludes the HttpParams; split() also drops a query or #fragment written into the URL string itself.
  const call = `${req.method} ${req.url.split(/[?#]/)[0]}`;
  let finished = false;

  logger.debug('http', `${call} ...`);

  // The request could be changed here first, e.g. next(req.clone({ setHeaders: {...} })): requests are immutable,
  // so an interceptor clones them. Step 3's token interceptor does exactly that.
  return next(req).pipe(
    // tap = look at what flows past without changing it.
    tap({
      next: (event) => {
        // A call emits several events (Sent, then the Response); only the Response has a status.
        if (event.type === HttpEventType.Response) {
          finished = true;
          logger.info('http', `${call} -> ${event.status} (${elapsed()} ms)`);
        }
      },
      error: (error: unknown) => {
        finished = true;
        // status 0 = no HTTP answer at all (network down, CORS block, request aborted).
        const status = error instanceof HttpErrorResponse ? error.status : 'error';
        logger.warn('http', `${call} -> ${status} (${elapsed()} ms)`);
      },
    }),
    // finalize runs once the call is over for any reason, including when the caller unsubscribes early
    // (e.g. switchMap cancelling an older search).
    finalize(() => {
      if (!finished) {
        logger.debug('http', `${call} -> cancelled (${elapsed()} ms)`);
      }
    }),
  );
};
