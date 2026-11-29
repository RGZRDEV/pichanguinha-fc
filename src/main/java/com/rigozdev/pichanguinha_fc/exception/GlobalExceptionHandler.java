package com.rigozdev.pichanguinha_fc.exception;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(ResourceNotFoundException.class)
	public ProblemDetail handleNotFound(ResourceNotFoundException ex) {
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
		detail.setTitle("Resource Not Found");
		return detail;
	}

	@ExceptionHandler({
			MethodArgumentNotValidException.class,
			ConstraintViolationException.class,
			MethodArgumentTypeMismatchException.class,
			IllegalArgumentException.class
	})
	public ProblemDetail handleBadRequest(Exception ex) {
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request parameters.");
		detail.setTitle("Bad Request");
		return detail;
	}

	@ExceptionHandler(ExternalProviderException.class)
	public ProblemDetail handleProviderFailure(ExternalProviderException ex) {
		log.warn("External provider error: {}", ex.getMessage());
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(
				HttpStatus.BAD_GATEWAY,
				"Upstream football data provider is temporarily unavailable."
		);
		detail.setTitle("External Provider Error");
		return detail;
	}

	@ExceptionHandler(Exception.class)
	public ProblemDetail handleUnexpected(Exception ex) {
		log.error("Unhandled server error", ex);
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(
				HttpStatus.INTERNAL_SERVER_ERROR,
				"An unexpected internal error occurred."
		);
		detail.setTitle("Internal Server Error");
		return detail;
	}
}
