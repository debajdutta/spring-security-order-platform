import { TestBed } from '@angular/core/testing';

import { Logger } from '../logging/logger';
import { ApiError } from './api-error';
import { SystemErrors } from './system-errors';

describe('SystemErrors', () => {
  let service: SystemErrors;

  beforeEach(() => {
    TestBed.configureTestingModule({});
    service = TestBed.inject(SystemErrors);
  });

  it('keeps the latest reported problem until dismissed', () => {
    expect(service.latest()).toBeNull();

    service.report(new ApiError(500, 'first'));
    service.report(new ApiError(0, 'second'));
    expect(service.latest()).toEqual({ kind: 'api', message: 'second', status: 0 });

    service.dismiss();
    expect(service.latest()).toBeNull();
  });

  it('logs the failed call by its path, without query parameters', () => {
    const logger = TestBed.inject(Logger);
    spyOn(logger, 'warn');
    service.report(new ApiError(500, 'Server error', {}, 'http://localhost:4200/api/v1/orders?customer=Jane'));
    expect(logger.warn).toHaveBeenCalledWith('errors', 'Server error (http://localhost:4200/api/v1/orders)');
  });

  it('also holds unexpected errors (from the global ErrorHandler)', () => {
    service.reportUnexpected('Something went wrong');
    expect(service.latest()).toEqual({ kind: 'unexpected', message: 'Something went wrong' });
  });
});
