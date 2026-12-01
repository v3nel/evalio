package fr.evalio.backend.common.error;

import java.util.Objects;

import org.springframework.http.HttpStatus;

public class ApiException extends RuntimeException {

	private final ErrorCode errorCode;
	private final HttpStatus status;

	public ApiException(ErrorCode errorCode) {
		this(errorCode, errorCode.defaultMessage());
	}

	public ApiException(ErrorCode errorCode, String message) {
		this(errorCode, errorCode.status(), message, null);
	}

	public ApiException(ErrorCode errorCode, String message, Throwable cause) {
		this(errorCode, errorCode.status(), message, cause);
	}

	public ApiException(ErrorCode errorCode, HttpStatus status, String message, Throwable cause) {
		super((message == null || message.isBlank()) ? Objects.requireNonNull(errorCode).defaultMessage() : message,
				cause);
		this.errorCode = Objects.requireNonNull(errorCode, "errorCode ne doit pas être null");
		this.status = Objects.requireNonNull(status, "status ne doit pas être null");
	}

	public ErrorCode errorCode() {
		return errorCode;
	}

	public HttpStatus status() {
		return status;
	}

}
