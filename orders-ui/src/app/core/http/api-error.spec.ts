import { HttpErrorResponse } from '@angular/common/http';

import { ApiError, toApiError } from './api-error';

/** A pure function: no TestBed needed, just inputs and outputs. */
describe('toApiError', () => {
  const error = (status: number, body: unknown = null) =>
    new HttpErrorResponse({ status, error: body, url: '/api/v1/orders' });

  it('returns an ApiError (an Error subclass) with the status and URL', () => {
    const e = toApiError(error(403));
    expect(e).toBeInstanceOf(ApiError);
    expect(e).toBeInstanceOf(Error);
    expect(e.status).toBe(403);
    expect(e.url).toBe('/api/v1/orders');
  });

  it('uses order-service\'s Problem Details "detail" for 404 and 409', () => {
    expect(toApiError(error(404, { title: 'Resource not found', detail: 'Order with id 7 not found' })).message).toBe(
      'Not found (404): Order with id 7 not found',
    );
    expect(toApiError(error(409, { detail: 'Only CREATED orders can be confirmed' })).message).toContain(
      'Only CREATED orders can be confirmed',
    );
  });

  it('uses the detail of a 503 (a service order-service needs is down)', () => {
    const e = toApiError(error(503, { title: 'Stock check unavailable', detail: "Stock can't be checked right now. Please try again in a moment." }));
    expect(e.message).toBe("Temporarily unavailable (503): Stock can't be checked right now. Please try again in a moment.");
    expect(e.isSystemError).toBeTrue();
  });

  it('keeps the field errors of a 400', () => {
    const e = toApiError(error(400, { title: 'Validation error', errors: { product: 'must not be blank' } }));
    expect(e.fieldErrors).toEqual({ product: 'must not be blank' });
    expect(e.message).toContain('Some fields are not valid');
  });

  it('explains 0, 401 and 5xx in its own words, and marks 0 and 5xx as system errors', () => {
    expect(toApiError(error(0)).message).toContain('No answer from order-service');
    expect(toApiError(error(401)).message).toContain('not signed in');
    expect(toApiError(error(503)).message).toContain('had a problem (503)');

    expect(toApiError(error(0)).isSystemError).toBeTrue();
    expect(toApiError(error(500)).isSystemError).toBeTrue();
    expect(toApiError(error(403)).isSystemError).toBeFalse();
  });

  it('copes with a body that is not JSON', () => {
    const e = toApiError(error(502, '<html>Bad Gateway</html>'));
    expect(e.message).toContain('502');
    expect(e.fieldErrors).toEqual({});
  });
});
