import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { SystemErrors } from '../../core/http/system-errors';

/**
 * A red bar under the header for system errors (order-service down, 5xx), on every page.
 * It only displays what SystemErrors holds; errorInterceptor decides what goes there.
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
