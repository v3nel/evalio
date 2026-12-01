package fr.evalio.backend.common.error;

import org.springframework.http.HttpStatus;

/**
 * Exception métier levée lorsqu'une ressource demandée n'existe pas (HTTP 404).
 */
public class NotFoundException extends ApiException {

	public NotFoundException(String message) {
		super(ErrorCode.NOT_FOUND, HttpStatus.NOT_FOUND, message, null);
	}

	public NotFoundException(ErrorCode errorCode, String message) {
		super(errorCode, HttpStatus.NOT_FOUND, message, null);
	}

	public static NotFoundException student(String message) {
		return new NotFoundException(ErrorCode.STUDENT_NOT_FOUND, message);
	}

}
