import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { SystemErrors } from '../../core/http/system-errors';

/**
 * A red bar under the header for system problems, on every page: order-service down or a 5xx (errorInterceptor),
 * or an exception nobody caught (AppErrorHandler, step 2.5). It only displays what SystemErrors holds.
 *
 * Created with `npx ng generate component layout/error-banner`.
 */
@Component({
  selector: 'app-error-banner',
  imports: [],
  templateUrl: './error-banner.html',
  styleUrl: './error-banner.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ErrorBanner {
  protected readonly errors = inject(SystemErrors);
}
