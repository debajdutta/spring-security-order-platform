import { TestBed } from '@angular/core/testing';

import { LOG_LEVEL, Logger } from './logger';

describe('Logger', () => {
  // spyOn replaces console.info etc. for the duration of each test and records the calls (nothing is printed).
  beforeEach(() => {
    spyOn(console, 'debug');
    spyOn(console, 'info');
    spyOn(console, 'warn');
  });

  it('should be created', () => {
    TestBed.configureTestingModule({});
    expect(TestBed.inject(Logger)).toBeTruthy();
  });

  it('is a singleton: every inject() gets the same instance', () => {
    TestBed.configureTestingModule({});
    expect(TestBed.inject(Logger)).toBe(TestBed.inject(Logger));
  });

  it('writes one formatted line: [orders-ui] time LEVEL scope message', () => {
    // Say which level this test needs instead of relying on a default (test-providers.ts sets 'warn').
    TestBed.configureTestingModule({ providers: [{ provide: LOG_LEVEL, useValue: 'debug' }] });
    TestBed.inject(Logger).info('app', 'Started');

    expect(console.info).toHaveBeenCalledWith(
      jasmine.stringMatching(/^\[orders-ui\] \d\d:\d\d:\d\d\.\d{3} INFO  app {8}Started$/),
    );
  });

  it('skips levels below the configured LOG_LEVEL', () => {
    // Override the token for this test only: the same mechanism app.config.ts uses.
    TestBed.configureTestingModule({ providers: [{ provide: LOG_LEVEL, useValue: 'warn' }] });
    const logger = TestBed.inject(Logger);

    logger.debug('test', 'hidden');
    logger.info('test', 'hidden');
    logger.warn('test', 'shown');

    expect(console.debug).not.toHaveBeenCalled();
    expect(console.info).not.toHaveBeenCalled();
    expect(console.warn).toHaveBeenCalledTimes(1);
  });
});
