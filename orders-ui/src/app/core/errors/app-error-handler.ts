import { ErrorHandler, Injectable, inject } from '@angular/core';
import { ApiError } from '../http/api-error';
import { SystemErrors } from '../http/system-errors';
import { Logger } from '../logging/logger';

/**
 * The app's global ErrorHandler: where every exception that NOBODY caught ends up (step 2.5).
 *
 * Angular calls ErrorHandler.handleError(error) for:
 *  - exceptions thrown in event handlers ((click)="..."), lifecycle hooks (ngOnInit...) and templates;
 *  - errors that reach the browser itself: uncaught errors and unhandled Promise rejections, forwarded by
 *    provideBrowserGlobalErrorListeners() in app.config.ts;
 *  - an Observable that fails while its subscriber has no error callback (RxJS rethrows it).
 * The default ErrorHandler only does console.error(error). This one replaces it (app.config.ts:
 * { provide: ErrorHandler, useClass: AppErrorHandler }) to:
 *   1. log it through our Logger, with the Error object so DevTools shows the stack trace;
 *   2. show a generic message in the banner, so the user knows something went wrong (and nothing silently fails).
 * In a real deployment this is also where errors are sent to monitoring (Application Insights, Sentry...).
 *
 * Rules for an error handler: it must never throw (it would have nowhere to go), and it doesn't try to "fix"
 * anything; it records and informs. HTTP errors that pages handle never get here (errorInterceptor + the page's
 * error callback deal with them).
 *
 * Written by hand: ErrorHandler is a class to extend/implement, no generator.
 */
@Injectable()
export class AppErrorHandler implements ErrorHandler {
  private readonly logger = inject(Logger);
  private readonly systemErrors = inject(SystemErrors);

  /** [bug-flow 2] Angular (or the browser listener) calls this with whatever was thrown. */
  handleError(error: unknown): void {
    try {
      // An ApiError arriving here means a call failed and the code that made it had no error callback.
      if (error instanceof ApiError) {
        this.logger.warn('errors', `Unhandled API error: ${error.message}`, error);
        this.systemErrors.reportUnexpected(error.message);
        return;
      }

      // [bug-flow 3] A bug. Log the Error object itself (stack trace in DevTools), show a generic sentence.
      const message = error instanceof Error ? error.message : String(error);
      this.logger.error('errors', `Unexpected error: ${message}`, error);
      this.systemErrors.reportUnexpected('Something went wrong in the app. Try again, or reload the page.');
    } catch (handlerFailure) {
      // Last resort: never let the error handler itself throw.
      console.error('AppErrorHandler failed while handling', error, handlerFailure);
    }
  }
}
