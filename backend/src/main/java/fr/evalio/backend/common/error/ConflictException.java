package fr.evalio.backend.common.error;

import org.springframework.http.HttpStatus;

/**
 * Exception métier levée lorsqu'une opération entre en conflit avec l'état courant
 * (doublon, synchronisation déjà en cours, etc. — HTTP 409).
 */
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
