package fr.evalio.backend.common.error;

import org.springframework.http.HttpStatus;

public class ConflictException extends ApiException {

	public ConflictException(String message) {
		super(ErrorCode.CONFLICT, HttpStatus.CONFLICT, message, null);
	}

	public ConflictException(ErrorCode errorCode, String message) {
		super(errorCode, HttpStatus.CONFLICT, message, null);
	}

	public static ConflictException syncRunning(String message) {
		return new ConflictException(ErrorCode.SYNC_RUNNING, message);
	}

}
