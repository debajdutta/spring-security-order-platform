import { provideHttpClient } from '@angular/common/http';
import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter } from '@angular/router';

import { environment } from '../environments/environment';
import { routes } from './app.routes';
import { LOG_LEVEL } from './core/logging/logger';

/**
 * Application-wide providers: the root injector's configuration (what used to be AppModule's `providers`).
 * Services marked `providedIn: 'root'` (like Logger) don't need to be listed; values without a class do.
 */
export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes),
    // Makes HttpClient injectable. Step 1.5 adds interceptors here: provideHttpClient(withInterceptors([...])).
    provideHttpClient(),
    // The level now comes from the environment file: 'debug' for ng serve, 'info' for a production build.
    { provide: LOG_LEVEL, useValue: environment.logLevel },
  ],
};
