/**
 * Settings for the PRODUCTION build (`ng build`). Only values that are safe to keep in git: no secrets, no IDs.
 * Created with `npx ng generate environments`; angular.json swaps in environment.development.ts for development
 * builds (`ng serve`), see "fileReplacements" there. Both files must export the same shape.
 */
export const environment = {
  production: true,
  /** Relative: the page and the API share one origin (in development through the proxy in proxy.conf.json). */
  apiBaseUrl: '/api/v1',
  /** order-service's public health endpoint (Spring Boot Actuator). */
  healthUrl: '/actuator/health',
  /** Lowest level the Logger writes: 'debug' | 'info' | 'warn' | 'error'. */
  logLevel: 'info' as const,
};
