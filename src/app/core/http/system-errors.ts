import { Injectable, inject, signal } from '@angular/core';
import { Logger } from '../logging/logger';
import { ApiError } from './api-error';

/**
 * The latest "system" error (order-service not answering, or a 5xx), for the banner under the header.
 *
 * A tiny state service: errorInterceptor writes to it, the ErrorBanner component reads it. Neither knows the other;
 * they share this service through DI. The same pattern as BackendHealth (1.4): private writable signal, public
 * read-only one.
 *
 * Created with `npx ng generate service core/http/system-errors`.
 */
@Injectable({ providedIn: 'root' })
export class SystemErrors {
  private readonly logger = inject(Logger);
  private readonly latestSignal = signal<ApiError | null>(null);

  /** [error-flow 4] Read by the banner: null = nothing to show. */
  readonly latest = this.latestSignal.asReadonly();

  /** [error-flow 3] Called by errorInterceptor. Only the latest one is kept. */
  report(error: ApiError): void {
    this.latestSignal.set(error);
    this.logger.warn('errors', `${error.message} (${error.url ?? 'unknown URL'})`);
  }

  /** Called when the user closes the banner. */
  dismiss(): void {
    this.latestSignal.set(null);
  }
}
