import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable, catchError, map, of } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Logger } from '../logging/logger';

export type BackendStatus = 'checking' | 'up' | 'down';

/** What Spring Boot Actuator returns from /actuator/health (only the field we use). */
interface HealthResponse {
  status: string; // "UP", "DOWN", ...
}

/**
 * Is order-service running? Calls GET /actuator/health (public, no token) and keeps the answer in a signal that
 * any component can read. Its real purpose in step 1.4: the first HTTP call, and proof that the dev-server proxy
 * works (the browser calls localhost:4200, the proxy forwards to localhost:8080).
 *
 * Created with `npx ng generate service core/health/backend-health`.
 */
@Injectable({ providedIn: 'root' })
export class BackendHealth {
  private readonly http = inject(HttpClient);
  private readonly logger = inject(Logger);

  /** Private and writable: only this service changes the status. */
  private readonly statusSignal = signal<BackendStatus>('checking');

  /** Public and read-only: components can read status() but not set it. */
  readonly status = this.statusSignal.asReadonly();

  /** Starts a check. The result arrives later (asynchronously) and lands in the status signal. */
  check(): void {
    this.statusSignal.set('checking');
    this.logger.debug('health', `Checking ${environment.healthUrl}`);

    this.fetchStatus().subscribe((status) => {
      this.statusSignal.set(status);
      if (status === 'up') {
        this.logger.info('health', 'order-service is up (through the dev-server proxy)');
      } else {
        this.logger.warn('health', 'order-service is not reachable: is it running on :8080?');
      }
    });
  }

  /**
   * The HTTP call as an Observable: nothing is sent until someone subscribes (check() does).
   * pipe() chains operators that transform what flows through:
   *   map        - turn the JSON body into 'up' / 'down'
   *   catchError - turn an error (the proxy answers 500 when order-service is down) into 'down' instead of failing
   */
  private fetchStatus(): Observable<BackendStatus> {
    return this.http.get<HealthResponse>(environment.healthUrl).pipe(
      map((body) => (body.status === 'UP' ? 'up' : 'down') as BackendStatus),
      catchError((error: unknown) => {
        this.logger.debug('health', 'Health call failed', error);
        return of('down' as BackendStatus); // of() = an Observable that emits one value and completes
      }),
    );
  }
}
