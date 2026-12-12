import { Injectable, InjectionToken, inject } from '@angular/core';

export type LogLevel = 'debug' | 'info' | 'warn' | 'error';

const ORDER: Record<LogLevel, number> = { debug: 0, info: 1, warn: 2, error: 3 };

/**
 * The lowest level the Logger writes. An InjectionToken is a DI key for something that isn't a class (here a
 * string). The factory is the default, used when nobody provides a value: 'warn', so the unit tests (which don't
 * load app.config.ts) stay quiet. The app provides the real level in app.config.ts, from environment.ts.
 */
export const LOG_LEVEL = new InjectionToken<LogLevel>('LOG_LEVEL', {
  providedIn: 'root',
  factory: () => 'warn',
});

/**
 * One place for console logging, so every line has the same shape and the level is one setting:
 *
 *   [orders-ui] 10:42:07.118 INFO  app        Started
 *
 * Created with `npx ng generate service core/logging/logger`.
 * `providedIn: 'root'` registers it with the application's root injector: one shared instance (a singleton),
 * created the first time something asks for it, and left out of the build if nothing does (tree-shakable).
 *
 * Rules: never log tokens, passwords or customer data; identifiers and the signed-in user's name are fine.
 * Extra values are passed as separate arguments so DevTools shows them as expandable objects.
 */
@Injectable({ providedIn: 'root' })
export class Logger {
  /** A service can inject other things too: here the configured level. */
  private readonly minLevel = ORDER[inject(LOG_LEVEL)];

  debug(scope: string, message: string, ...details: unknown[]): void {
    this.write('debug', scope, message, details);
  }

  info(scope: string, message: string, ...details: unknown[]): void {
    this.write('info', scope, message, details);
  }

  warn(scope: string, message: string, ...details: unknown[]): void {
    this.write('warn', scope, message, details);
  }

  error(scope: string, message: string, ...details: unknown[]): void {
    this.write('error', scope, message, details);
  }

  private write(level: LogLevel, scope: string, message: string, details: unknown[]): void {
    if (ORDER[level] < this.minLevel) {
      return;
    }
    const time = new Date().toISOString().substring(11, 23); // HH:mm:ss.SSS (UTC)
    const line = `[orders-ui] ${time} ${level.toUpperCase().padEnd(5)} ${scope.padEnd(10)} ${message}`;
    // console.debug is hidden in Chrome unless "Verbose" is ticked in the DevTools level filter.
    console[level](line, ...details);
  }
}
