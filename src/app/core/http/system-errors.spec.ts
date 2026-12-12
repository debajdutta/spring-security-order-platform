import { TestBed } from '@angular/core/testing';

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

  it('also holds unexpected errors (from the global ErrorHandler)', () => {
    service.reportUnexpected('Something went wrong');
    expect(service.latest()).toEqual({ kind: 'unexpected', message: 'Something went wrong' });
  });
});
