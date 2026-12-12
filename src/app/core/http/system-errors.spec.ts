import { TestBed } from '@angular/core/testing';

import { ApiError } from './api-error';
import { SystemErrors } from './system-errors';

describe('SystemErrors', () => {
  it('keeps the latest reported error until dismissed', () => {
    TestBed.configureTestingModule({});
    const service = TestBed.inject(SystemErrors);
    expect(service.latest()).toBeNull();

    service.report(new ApiError(500, 'first'));
    service.report(new ApiError(0, 'second'));
    expect(service.latest()?.message).toBe('second');

    service.dismiss();
    expect(service.latest()).toBeNull();
  });
});
