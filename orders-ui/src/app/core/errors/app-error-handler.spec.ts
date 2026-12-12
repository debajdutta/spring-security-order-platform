import { ChangeDetectionStrategy, Component, ErrorHandler } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { ApiError } from '../http/api-error';
import { SystemErrors } from '../http/system-errors';
import { Logger } from '../logging/logger';
import { AppErrorHandler } from './app-error-handler';

describe('AppErrorHandler', () => {
  let handler: AppErrorHandler;
  let logger: jasmine.SpyObj<Logger>;
  let systemErrors: SystemErrors;

  beforeEach(() => {
    logger = jasmine.createSpyObj<Logger>('Logger', ['debug', 'info', 'warn', 'error']);
    TestBed.configureTestingModule({
      // By default TestBed rethrows errors from components so tests fail loudly. Here we WANT them to reach the
      // ErrorHandler like in the real app, so that's switched off for this file.
      rethrowApplicationErrors: false,
      providers: [
        // Registered exactly as in app.config.ts.
        { provide: ErrorHandler, useClass: AppErrorHandler },
        { provide: Logger, useValue: logger },
      ],
    });
    handler = TestBed.inject(ErrorHandler) as AppErrorHandler;
    systemErrors = TestBed.inject(SystemErrors);
  });

  it('logs a bug with the Error object (for the stack trace) and shows a generic banner message', () => {
    const bug = new TypeError("Cannot read properties of undefined (reading 'id')");
    handler.handleError(bug);

    expect(logger.error).toHaveBeenCalledWith('errors', jasmine.stringMatching(/Unexpected error: Cannot read/), bug);
    expect(systemErrors.latest()).toEqual({
      kind: 'unexpected',
      message: 'Something went wrong in the app. Try again, or reload the page.',
    });
  });

  it('shows the message of an ApiError nobody handled', () => {
    handler.handleError(new ApiError(404, 'Not found (404): Order with id 7 not found'));

    expect(logger.warn).toHaveBeenCalled();
    expect(systemErrors.latest()?.message).toBe('Not found (404): Order with id 7 not found');
  });

  it('accepts things that are not Error objects (anything can be thrown in JavaScript)', () => {
    handler.handleError('a plain string');
    expect(logger.error).toHaveBeenCalledWith('errors', 'Unexpected error: a plain string', 'a plain string');
  });

  it('never throws itself, even if logging fails', () => {
    logger.error.and.throwError('logging broke');
    spyOn(console, 'error'); // the last-resort line; keep the test output clean
    expect(() => handler.handleError(new Error('x'))).not.toThrow();
  });

  it('receives an exception thrown in a click handler', async () => {
    @Component({
      template: `<button (click)="boom()">Boom</button>`,
      changeDetection: ChangeDetectionStrategy.OnPush,
    })
    class Thrower {
      boom(): void {
        throw new Error('Boom (test)');
      }
    }
    const fixture = TestBed.createComponent(Thrower);
    await fixture.whenStable();

    (fixture.nativeElement as HTMLElement).querySelector('button')!.click();

    expect(logger.error).toHaveBeenCalledWith('errors', 'Unexpected error: Boom (test)', jasmine.any(Error));
  });
});
