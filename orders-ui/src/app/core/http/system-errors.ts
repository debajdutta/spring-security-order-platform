import { Injectable, inject, signal } from '@angular/core';
import { Logger } from '../logging/logger';
import { ApiError } from './api-error';

/** What the banner shows. kind says where it came from: a failed API call, or a bug in the app (step 2.5). */
export interface SystemMessage {
  kind: 'api' | 'unexpected';
  message: string;
  /** HTTP status for kind 'api'. */
  status?: number;
}

/**
 * The latest "system" problem, for the banner under the header:
 *  - kind 'api':        order-service not answering or a 5xx (reported by errorInterceptor, step 2.4);
 *  - kind 'unexpected': a bug, i.e. an exception nobody caught (reported by AppErrorHandler, step 2.5).
 *
 * A tiny state service: the reporters write to it, the ErrorBanner component reads it. None of them knows the
 * others; they share this service through DI. Private writable signal, public read-only one (as in BackendHealth).
 *
 * Created with `npx ng generate service core/http/system-errors`.
 */
@Injectable({ providedIn: 'root' })
export class SystemErrors {
  private readonly logger = inject(Logger);
  private readonly latestSignal = signal<SystemMessage | null>(null);

  /** [error-flow 4] [bug-flow 4] Read by the banner: null = nothing to show. */
  readonly latest = this.latestSignal.asReadonly();

  /** [error-flow 3] Called by errorInterceptor for 0 / 5xx on our API. Only the latest message is kept. */
  report(error: ApiError): void {
    this.latestSignal.set({ kind: 'api', message: error.message, status: error.status });
    // The failed call's path only (e.g. /api/v1/orders): the full URL could carry query parameters (see loggingInterceptor).
    this.logger.warn('errors', `${error.message} (${error.url?.split(/[?#]/)[0] ?? 'unknown URL'})`);
  }

  /** [bug-flow 3] Called by AppErrorHandler: a generic message for the user; the details are in the console. */
  reportUnexpected(message: string): void {
    this.latestSignal.set({ kind: 'unexpected', message });
  }

  /** Called when the user closes the banner. */
  dismiss(): void {
    this.latestSignal.set(null);
  }
}
