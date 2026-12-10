import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { TitleStrategy, provideRouter } from '@angular/router';

import { environment } from '../environments/environment';
import { routes } from './app.routes';
import { loggingInterceptor } from './core/http/logging-interceptor';
import { LOG_LEVEL } from './core/logging/logger';
import { AppTitleStrategy } from './core/routing/app-title-strategy';

/**
 * Application-wide providers: the root injector's configuration (what used to be AppModule's `providers`).
 * Services marked `providedIn: 'root'` (like Logger) don't need to be listed; values without a class do.
 */
export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes),
    // Replace the router's default TitleStrategy with ours: tab titles "<page> | Orders UI" + a log line per page.
    { provide: TitleStrategy, useClass: AppTitleStrategy },
    // Every HttpClient call passes through these interceptors, in this order (and back in reverse order).
    // Step 2 adds an error interceptor to this list, step 3 the one that attaches the sign-in token.
    provideHttpClient(withInterceptors([loggingInterceptor])),
    // The level comes from the environment file: 'debug' for ng serve, 'info' for a production build.
    { provide: LOG_LEVEL, useValue: environment.logLevel },
  ],
};
