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
 * Only method and URL are logged, never headers or bodies: from step 3 the Authorization header carries a token,
 * and bodies can contain customer data.
 */
export const loggingInterceptor: HttpInterceptorFn = (req, next) => {
  // inject() works here because Angular runs interceptors in an injection context.
  const logger = inject(Logger);
  const started = performance.now();
  const elapsed = () => Math.round(performance.now() - started);
  const call = `${req.method} ${req.urlWithParams}`;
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
