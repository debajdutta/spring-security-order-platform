import { HTTP_INTERCEPTORS } from '@angular/common/http';
import { EnvironmentProviders, Provider, inject } from '@angular/core';
import {
  MSAL_GUARD_CONFIG,
  MSAL_INSTANCE,
  MSAL_INTERCEPTOR_CONFIG,
  MsalBroadcastService,
  MsalGuard,
  MsalGuardConfiguration,
  MsalInterceptor,
  MsalInterceptorConfiguration,
  MsalService,
} from '@azure/msal-angular';
import {
  BrowserCacheLocation,
  IPublicClientApplication,
  InteractionType,
  LogLevel as MsalLogLevel,
  PublicClientApplication,
} from '@azure/msal-browser';
import { environment } from '../../../environments/environment';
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
 * Step 3.3 adds:
 *  - MsalGuard + MSAL_GUARD_CONFIG: "sign in first" for protected routes (used through signedInGuard);
 *  - MsalInterceptor + MSAL_INTERCEPTOR_CONFIG: attaches an access token to calls to order-service.
 * Older apps (NgModules) did the same with MsalModule.forRoot(...) in AppModule.
 */
export function provideMsal(config: EntraConfig): (Provider | EnvironmentProviders)[] {
  return [
    // useFactory runs in an injection context, so inject() works inside it.
    { provide: MSAL_INSTANCE, useFactory: () => createMsalInstance(config, inject(Logger)) },
    MsalService,
    MsalBroadcastService,
    // [api-flow 2] Step 3.3: the guard and its settings.
    { provide: MSAL_GUARD_CONFIG, useValue: createGuardConfig(config) },
    MsalGuard,
    // [api-flow 4] Step 3.3: MsalInterceptor is a CLASS interceptor (the pre-v15 style), registered with the
    // HTTP_INTERCEPTORS multi-provider. app.config.ts adds withInterceptorsFromDi() so HttpClient runs it, AFTER our
    // functional interceptors.
    { provide: MSAL_INTERCEPTOR_CONFIG, useValue: createInterceptorConfig(config) },
    { provide: HTTP_INTERCEPTORS, useClass: MsalInterceptor, multi: true },
  ];
}

/**
 * [api-flow 2] MsalGuard settings: when nobody is signed in, sign in with a full-page redirect, asking for the
 * order-service scopes. After the sign-in, MSAL brings the user back to the page they wanted.
 * loginFailedRoute: if the sign-in fails, show /login (it displays the error).
 */
export function createGuardConfig(config: EntraConfig): MsalGuardConfiguration {
  return {
    interactionType: InteractionType.Redirect,
    authRequest: { scopes: [...config.apiScopes] },
    loginFailedRoute: '/login',
  };
}

/**
 * [api-flow 4] The protectedResourceMap: which URLs get a token, and for which scopes. An ALLOW-list, like the dev
 * token's prefix check: URLs not in the map (e.g. /actuator/health, other sites) never get a token.
 *
 *  - Key '/api/v1/*': relative, so MSAL makes it absolute with the page's origin (http://localhost:4200/api/v1/*),
 *    which is what HttpClient calls through the proxy. The '/*' matters: MSAL Angular v5 matches STRICTLY, and a
 *    bare '/api/v1' would match only that exact path (silent 401s).
 *  - strictMatching set explicitly (it's the v5 default; leaving it unset logs a warning).
 */
export function createInterceptorConfig(config: EntraConfig): MsalInterceptorConfiguration {
  return {
    interactionType: InteractionType.Redirect,
    protectedResourceMap: new Map([[`${environment.apiBaseUrl}/*`, [...config.apiScopes]]]),
    strictMatching: true,
  };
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
