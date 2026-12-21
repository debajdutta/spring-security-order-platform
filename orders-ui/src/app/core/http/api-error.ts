import { HttpErrorResponse } from '@angular/common/http';
import { ProblemDetails } from '../orders/order.model';

/**
 * The ONE error type every page receives from an HTTP call (since step 2.4).
 *
 * errorInterceptor converts Angular's HttpErrorResponse into an ApiError, so a page doesn't need to know about HTTP
 * statuses, Problem Details bodies or network failures: it shows error.message, and for a form also
 * error.fieldErrors. The status stays available for the few places that react to one (e.g. "403 → add a hint").
 *
 * A class (not an interface) so `err instanceof ApiError` works, and `extends Error` so it has a stack trace and
 * reads like any other error in the console.
 */
export class ApiError extends Error {
  constructor(
    /** HTTP status; 0 = no HTTP answer at all (server down, network, CORS). */
    readonly status: number,
    /** A sentence for the user. */
    message: string,
    /** For 400 validation errors: field → server's message, e.g. { product: 'must not be blank' }. */
    readonly fieldErrors: Record<string, string> = {},
    /** The request URL, for logs. */
    readonly url: string | null = null,
  ) {
    super(message); // sets this.message
    this.name = 'ApiError';
  }

  /** "No answer" or a server failure: something wrong with the system, not with what the user did. */
  get isSystemError(): boolean {
    return this.status === 0 || this.status >= 500;
  }
}

/**
 * Turns Angular's HttpErrorResponse into an ApiError with a message a person can act on.
 *
 * order-service answers errors with Problem Details (RFC 9457): { title, status, detail, errors? }. Its detail is
 * already written for people for 404 ("Order with id 7 not found"), 409 (business rules, e.g. "Not enough stock for
 * this product.") and 503 (phase 7: "Stock can't be checked right now..." when inventory-service is down), so it's used
 * there. For the others our own wording explains what to do, since the server's text is generic ("Access denied").
 *
 * Exported and free of Angular DI, so it's easy to unit-test (api-error.spec.ts).
 */
export function toApiError(err: HttpErrorResponse): ApiError {
  // err.error is the parsed response body: Problem Details JSON, or a string/null for non-JSON answers.
  const problem: ProblemDetails | null = err.error && typeof err.error === 'object' ? (err.error as ProblemDetails) : null;
  const detail = problem?.detail;

  const message = ((): string => {
    switch (err.status) {
      case 0:
        return 'No answer from order-service: is it running? (Or the network is down.)';
      case 400:
        return problem?.errors ? 'Some fields are not valid (400): see the messages below.' : `The request was not valid (400)${detail ? `: ${detail}` : '.'}`;
      case 401:
        return 'You are not signed in, or your sign-in expired (401).';
      case 403:
        return 'You are not allowed to do this (403): it needs a scope or role your token does not have.';
      case 404:
        return `Not found (404)${detail ? `: ${detail}` : '.'}`;
      case 409:
        return `Not possible right now (409)${detail ? `: ${detail}` : '.'}`;
      case 503:
        // order-service is up but a service it needs isn't: its detail says which (and to try again)
        if (detail) {
          return `Temporarily unavailable (503): ${detail}`;
        }
        return `order-service had a problem (503). Please try again later.`;
      default:
        return err.status >= 500
          ? `order-service had a problem (${err.status}). Please try again later.`
          : `order-service answered ${err.status}${detail ? `: ${detail}` : '.'}`;
    }
  })();

  return new ApiError(err.status, message, problem?.errors ?? {}, err.url);
}
