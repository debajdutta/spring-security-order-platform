import { EnvironmentProviders, Provider, inject } from '@angular/core';
import { MSAL_INSTANCE, MsalBroadcastService, MsalService } from '@azure/msal-angular';
import {
  BrowserCacheLocation,
  IPublicClientApplication,
  LogLevel as MsalLogLevel,
  PublicClientApplication,
} from '@azure/msal-browser';
import { Logger } from '../logging/logger';
import { EntraConfig } from './entra-config';

/**
 * [login-flow 2] The providers MSAL Angular needs, added to app.config.ts only when entra.json was found.
 *
 *  - MSAL_INSTANCE: the msal-browser PublicClientApplication that does the real work (redirects, PKCE, token
 *    cache, silent renewal). "Public client" = no secret; the browser can't keep one.
 *  - MsalService: an Angular wrapper around it that returns Observables instead of Promises.
 *  - MsalBroadcastService: MSAL's events as Observables, e.g. inProgress$ ("is a sign-in running?").
 *
 * Step 3.3 adds MsalGuard (routes) and MsalInterceptor (attach tokens to order-service calls).
 * Older apps (NgModules) did the same with MsalModule.forRoot(...) in AppModule.
 */
export function provideMsal(config: EntraConfig): (Provider | EnvironmentProviders)[] {
  return [
    // useFactory runs in an injection context, so inject() works inside it.
    { provide: MSAL_INSTANCE, useFactory: () => createMsalInstance(config, inject(Logger)) },
    MsalService,
    MsalBroadcastService,
  ];
}

/** Separate function so the settings are easy to read (and to test). */
export function createMsalInstance(config: EntraConfig, logger: Logger): IPublicClientApplication {
  return new PublicClientApplication({
    auth: {
      clientId: config.clientId,
      authority: config.authority,
      // MSAL Browser v5: the redirect URI is a small "redirect bridge" page (features/redirect) that hands Entra's
      // answer back to the app. Must match the app registration exactly (Terraform sets it).
      redirectUri: config.redirectUri,
      postLogoutRedirectUri: config.postLogoutRedirectUri,
    },
    cache: {
      // sessionStorage: tokens are per tab and gone when the tab closes. localStorage would survive restarts and
      // be shared by tabs, but is the most exposed to XSS. A BFF (phase 8) keeps them out of the browser entirely.
      cacheLocation: BrowserCacheLocation.SessionStorage,
    },
    system: {
      loggerOptions: {
        logLevel: MsalLogLevel.Warning,
        // Never let MSAL log personal data (user names, e-mails); messages that contain it are dropped below too.
        piiLoggingEnabled: false,
        loggerCallback: (level, message, containsPii) => {
          if (containsPii) {
            return;
          }
          if (level === MsalLogLevel.Error) {
            logger.error('msal', message);
          } else {
            logger.warn('msal', message);
          }
        },
      },
    },
  });
}
