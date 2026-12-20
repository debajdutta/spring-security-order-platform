package io.github.debajdutta.inventoryservice.stock;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Our own errors as RFC 9457 Problem Details, like Spring's (malformed JSON, a missing parameter, validation: those
 * come from Spring Boot's handler, {@code spring.mvc.problemdetails.enabled=true}). 401 and 403 are written by the
 * security filter chain (security/ProblemDetailsSecurityHandlers), which runs before any controller.
 * <p>
 * The detail never repeats the product name: the caller knows what it asked for, and a response that echoes input is
 * one more place for it to end up (logs of a proxy, a screenshot).
 */
@RestControllerAdvice
class StockExceptionHandler {

	@ExceptionHandler(ProductNotFoundException.class)
	ProblemDetail notFound(ProductNotFoundException ex) {
		ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
		pd.setTitle("Product not found");
		return pd;
	}
}
