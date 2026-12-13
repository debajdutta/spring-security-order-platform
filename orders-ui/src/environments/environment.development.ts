/**
 * Settings for DEVELOPMENT builds (`ng serve`, `ng build --configuration development`).
 * angular.json replaces environment.ts with this file for those builds ("fileReplacements").
 */
export const environment = {
  production: false,
  apiBaseUrl: '/api/v1',
  healthUrl: '/actuator/health',
  logLevel: 'debug' as const,
};
