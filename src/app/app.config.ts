import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter } from '@angular/router';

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
    // A provider = "when someone asks for LOG_LEVEL, give them this value". Try 'info' or 'warn'.
    { provide: LOG_LEVEL, useValue: 'debug' },
  ],
};
