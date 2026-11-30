package com.rigozdev.pichanguinha_fc.exception;

import jakarta.validation.ConstraintViolationException;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(ResourceNotFoundException.class)
	public ProblemDetail handleNotFound(ResourceNotFoundException ex) {
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
		detail.setTitle("Resource Not Found");
		return detail;
	}

	@ExceptionHandler(NoResourceFoundException.class)
	public ProblemDetail handleNoResourceFound(NoResourceFoundException ex) {
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(
				HttpStatus.NOT_FOUND,
				"Requested endpoint or resource was not found."
		);
		detail.setTitle("Not Found");
		return detail;
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	public ProblemDetail handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex) {
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(
				HttpStatus.METHOD_NOT_ALLOWED,
				"HTTP method '" + ex.getMethod() + "' is not supported for this endpoint."
		);
		detail.setTitle("Method Not Allowed");
		return detail;
	}

	@ExceptionHandler(HttpMediaTypeNotSupportedException.class)
	public ProblemDetail handleUnsupportedMediaType(HttpMediaTypeNotSupportedException ex) {
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(
				HttpStatus.UNSUPPORTED_MEDIA_TYPE,
				"Content-Type is not supported for this endpoint."
		);
		detail.setTitle("Unsupported Media Type");
		return detail;
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ProblemDetail handleUnreadableMessage(HttpMessageNotReadableException ex) {
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(
				HttpStatus.BAD_REQUEST,
				"Malformed or unreadable request body."
		);
		detail.setTitle("Bad Request");
		return detail;
	}

	@ExceptionHandler(MissingServletRequestParameterException.class)
	public ProblemDetail handleMissingParam(MissingServletRequestParameterException ex) {
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(
				HttpStatus.BAD_REQUEST,
				"Missing required request parameter: " + ex.getParameterName()
		);
		detail.setTitle("Bad Request");
		return detail;
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ProblemDetail handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
		String fieldErrors = ex.getBindingResult().getFieldErrors().stream()
				.map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
				.collect(Collectors.joining("; "));
		String message = fieldErrors.isBlank() ? "Invalid request payload." : fieldErrors;
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, message);
		detail.setTitle("Validation Error");
		return detail;
	}

	@ExceptionHandler({
			HandlerMethodValidationException.class,
			ConstraintViolationException.class,
			MethodArgumentTypeMismatchException.class,
			IllegalArgumentException.class
	})
	public ProblemDetail handleBadRequest(Exception ex) {
		String message;
		if (ex instanceof MethodArgumentTypeMismatchException mismatch) {
			message = "Invalid value for parameter '" + mismatch.getName() + "'.";
		} else if (ex instanceof IllegalArgumentException && ex.getMessage() != null && !ex.getMessage().isBlank()) {
			message = ex.getMessage();
		} else {
			message = "Invalid request parameters.";
		}
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, message);
		detail.setTitle("Bad Request");
		return detail;
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ProblemDetail handleDataIntegrityViolation(DataIntegrityViolationException ex) {
		log.warn("Data integrity violation: {}", ex.getMostSpecificCause().getMessage());
		ProblemDetail detail = ProblemDetail.forStatusAndDetail(
				HttpStatus.CONFLICT,
				"Data conflict while processing request."
		);
		detail.setTitle("Conflict");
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

	@ExceptionHandler(AsyncRequestNotUsableException.class)
	public void handleClientDisconnect(AsyncRequestNotUsableException ex) {
		// Standard SSE client disconnect; avoid writing a ProblemDetail to a closed stream.
		log.debug("Async/SSE connection closed by client: {}", ex.getMessage());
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
