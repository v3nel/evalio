package fr.evalio.backend.common.error;

import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ElementKind;
import jakarta.validation.Path;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingPathVariableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
	private static final String REQUEST_ID_MDC_KEY = "requestId";
	private static final String REQUEST_ID_HEADER = "X-Request-Id";
	private static final Comparator<FieldValidationError> FIELD_ERROR_ORDER = Comparator
		.comparing(FieldValidationError::field, Comparator.nullsLast(String::compareTo))
		.thenComparing(FieldValidationError::message, Comparator.nullsLast(String::compareTo));

	@ExceptionHandler({ AccessDeniedException.class, AuthenticationException.class })
	public void rethrowSecurityExceptions(RuntimeException ex) {
		throw ex;
	}

	@ExceptionHandler(NotFoundException.class)
	public ResponseEntity<ProblemDetail> handleNotFound(NotFoundException ex, HttpServletRequest request) {
		return problemResponse(ex.errorCode(), ex.status(), ex.getMessage(), ProblemDetails.instanceOf(request));
	}

	@ExceptionHandler(ConflictException.class)
	public ResponseEntity<ProblemDetail> handleConflict(ConflictException ex, HttpServletRequest request) {
		return problemResponse(ex.errorCode(), ex.status(), ex.getMessage(), ProblemDetails.instanceOf(request));
	}

	@ExceptionHandler(ApiException.class)
	public ResponseEntity<ProblemDetail> handleApiException(ApiException ex, HttpServletRequest request) {
		return problemResponse(ex.errorCode(), ex.status(), ex.getMessage(), ProblemDetails.instanceOf(request));
	}

	@ExceptionHandler(ConstraintViolationException.class)
	public ResponseEntity<ProblemDetail> handleConstraintViolation(
			ConstraintViolationException ex,
			HttpServletRequest request) {
		List<FieldValidationError> errors = ex.getConstraintViolations()
			.stream()
			.map(this::toFieldValidationError)
			.sorted(FIELD_ERROR_ORDER)
			.toList();
		ProblemDetail problem = ProblemDetails.validation(
				ErrorCode.VALIDATION.defaultMessage(),
				errors,
				ProblemDetails.instanceOf(request));
		return ResponseEntity.badRequest()
			.contentType(MediaType.APPLICATION_PROBLEM_JSON)
			.body(problem);
	}

	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(
			MethodArgumentNotValidException ex,
			HttpHeaders headers,
			HttpStatusCode status,
			WebRequest request) {
		List<FieldValidationError> errors = new ArrayList<>();
		for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
			errors.add(new FieldValidationError(fieldError.getField(), resolveMessage(fieldError)));
		}
		for (ObjectError globalError : ex.getBindingResult().getGlobalErrors()) {
			errors.add(new FieldValidationError(globalError.getObjectName(), resolveMessage(globalError)));
		}
		errors.sort(FIELD_ERROR_ORDER);

		ProblemDetail problem = ProblemDetails.validation(
				ErrorCode.VALIDATION.defaultMessage(),
				errors,
				ProblemDetails.instanceOf(request));
		return problemObjectResponse(problem, headers, HttpStatus.BAD_REQUEST);
	}

	@Override
	protected ResponseEntity<Object> handleHandlerMethodValidationException(
			HandlerMethodValidationException ex,
			HttpHeaders headers,
			HttpStatusCode status,
			WebRequest request) {
		List<FieldValidationError> errors = new ArrayList<>();
		for (ParameterValidationResult result : ex.getParameterValidationResults()) {
			if (result instanceof ParameterErrors parameterErrors) {
				for (FieldError fieldError : parameterErrors.getFieldErrors()) {
					errors.add(new FieldValidationError(fieldError.getField(), resolveMessage(fieldError)));
				}
				for (ObjectError globalError : parameterErrors.getGlobalErrors()) {
					errors.add(new FieldValidationError(globalError.getObjectName(), resolveMessage(globalError)));
				}
			}
			else {
				String parameterName = resolveParameterName(result.getMethodParameter());
				for (MessageSourceResolvable resolvable : result.getResolvableErrors()) {
					errors.add(new FieldValidationError(parameterName, resolveMessage(resolvable)));
				}
			}
		}
		for (MessageSourceResolvable resolvable : ex.getCrossParameterValidationResults()) {
			errors.add(new FieldValidationError("request", resolveMessage(resolvable)));
		}
		errors.sort(FIELD_ERROR_ORDER);

		ProblemDetail problem = ProblemDetails.validation(
				ErrorCode.VALIDATION.defaultMessage(),
				errors,
				ProblemDetails.instanceOf(request));
		return problemObjectResponse(problem, headers, HttpStatus.BAD_REQUEST);
	}

	/**
	 * JSON illisible, champ inconnu, type ou valeur d'enum invalide. Quand Jackson sait quel champ pose problème, il est
	 * renvoyé dans {@code errors[].field} (ex. {@code theme} pour {@code "pink"}) avec un message fixe : ni la valeur
	 * reçue ni le texte de l'exception ne sont recopiés (données saisies, détails internes de Jackson).
	 */
	@Override
	protected ResponseEntity<Object> handleHttpMessageNotReadable(
			HttpMessageNotReadableException ex,
			HttpHeaders headers,
			HttpStatusCode status,
			WebRequest request) {
		String message = "Corps de requête invalide ou illisible.";
		URI instance = ProblemDetails.instanceOf(request);
		FieldValidationError fieldError = fieldErrorOf(ex);
		ProblemDetail problem = (fieldError != null)
				? ProblemDetails.validation(message, List.of(fieldError), instance)
				: ProblemDetails.of(ErrorCode.VALIDATION, HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION.title(),
						message, instance);
		return problemObjectResponse(problem, headers, HttpStatus.BAD_REQUEST);
	}

	private static @Nullable FieldValidationError fieldErrorOf(HttpMessageNotReadableException ex) {
		if (!(ex.getCause() instanceof MismatchedInputException mismatch)) {
			return null;
		}
		String field = mismatch.getPath()
			.stream()
			.map(JacksonException.Reference::getPropertyName)
			.filter(name -> name != null && !name.isBlank())
			.collect(Collectors.joining("."));
		if (field.isEmpty()) {
			return null;
		}
		String reason = (mismatch instanceof UnrecognizedPropertyException) ? "Champ inconnu" : "Valeur invalide";
		return new FieldValidationError(field, reason);
	}

	@Override
	protected ResponseEntity<Object> handleMissingServletRequestParameter(
			MissingServletRequestParameterException ex,
			HttpHeaders headers,
			HttpStatusCode status,
			WebRequest request) {
		String parameterName = ex.getParameterName();
		String message = "Le paramètre requis '" + parameterName + "' est manquant.";
		ProblemDetail problem = ProblemDetails.validation(
				message,
				List.of(new FieldValidationError(parameterName, "Paramètre requis manquant")),
				ProblemDetails.instanceOf(request));
		return problemObjectResponse(problem, headers, HttpStatus.BAD_REQUEST);
	}

	@Override
	protected ResponseEntity<Object> handleTypeMismatch(
			TypeMismatchException ex,
			HttpHeaders headers,
			HttpStatusCode status,
			WebRequest request) {
		String fieldName = (ex instanceof MethodArgumentTypeMismatchException mismatch)
				? mismatch.getName()
				: ex.getPropertyName();
		URI instance = ProblemDetails.instanceOf(request);
		if (fieldName != null && !fieldName.isBlank()) {
			String message = "Le paramètre '" + fieldName + "' a une valeur invalide.";
			ProblemDetail problem = ProblemDetails.validation(
					message,
					List.of(new FieldValidationError(fieldName, "Format invalide")),
					instance);
			return problemObjectResponse(problem, headers, HttpStatus.BAD_REQUEST);
		}
		ProblemDetail problem = ProblemDetails.of(
				ErrorCode.VALIDATION,
				HttpStatus.BAD_REQUEST,
				ErrorCode.VALIDATION.title(),
				"Un paramètre de la requête a un format invalide.",
				instance);
		return problemObjectResponse(problem, headers, HttpStatus.BAD_REQUEST);
	}

	@Override
	protected ResponseEntity<Object> handleMissingPathVariable(
			MissingPathVariableException ex,
			HttpHeaders headers,
			HttpStatusCode status,
			WebRequest request) {
		ProblemDetail problem = ProblemDetails.of(
				ErrorCode.VALIDATION,
				HttpStatus.BAD_REQUEST,
				ErrorCode.VALIDATION.title(),
				"Paramètre d'URL requis manquant.",
				ProblemDetails.instanceOf(request));
		return problemObjectResponse(problem, headers, HttpStatus.BAD_REQUEST);
	}

	@Override
	protected ResponseEntity<Object> handleMissingServletRequestPart(
			MissingServletRequestPartException ex,
			HttpHeaders headers,
			HttpStatusCode status,
			WebRequest request) {
		String partName = ex.getRequestPartName();
		ProblemDetail problem = ProblemDetails.validation(
				"La partie requise '" + partName + "' est manquante.",
				List.of(new FieldValidationError(partName, "Partie requise manquante")),
				ProblemDetails.instanceOf(request));
		return problemObjectResponse(problem, headers, HttpStatus.BAD_REQUEST);
	}

	@Override
	protected ResponseEntity<Object> handleServletRequestBindingException(
			ServletRequestBindingException ex,
			HttpHeaders headers,
			HttpStatusCode status,
			WebRequest request) {
		ProblemDetail problem = ProblemDetails.of(
				ErrorCode.VALIDATION,
				HttpStatus.BAD_REQUEST,
				ErrorCode.VALIDATION.title(),
				"Paramètres ou en-têtes de requête invalides.",
				ProblemDetails.instanceOf(request));
		return problemObjectResponse(problem, headers, HttpStatus.BAD_REQUEST);
	}

	@Override
	protected ResponseEntity<Object> handleNoResourceFoundException(
			NoResourceFoundException ex,
			HttpHeaders headers,
			HttpStatusCode status,
			WebRequest request) {
		ProblemDetail problem = ProblemDetails.of(
				ErrorCode.NOT_FOUND,
				HttpStatus.NOT_FOUND,
				ErrorCode.NOT_FOUND.title(),
				ErrorCode.NOT_FOUND.defaultMessage(),
				ProblemDetails.instanceOf(request));
		return problemObjectResponse(problem, headers, HttpStatus.NOT_FOUND);
	}

	@Override
	protected ResponseEntity<Object> handleNoHandlerFoundException(
			NoHandlerFoundException ex,
			HttpHeaders headers,
			HttpStatusCode status,
			WebRequest request) {
		ProblemDetail problem = ProblemDetails.of(
				ErrorCode.NOT_FOUND,
				HttpStatus.NOT_FOUND,
				ErrorCode.NOT_FOUND.title(),
				ErrorCode.NOT_FOUND.defaultMessage(),
				ProblemDetails.instanceOf(request));
		return problemObjectResponse(problem, headers, HttpStatus.NOT_FOUND);
	}

	@Override
	protected ResponseEntity<Object> handleHttpRequestMethodNotSupported(
			HttpRequestMethodNotSupportedException ex,
			HttpHeaders headers,
			HttpStatusCode status,
			WebRequest request) {
		ProblemDetail problem = ProblemDetails.of(
				ErrorCode.VALIDATION,
				HttpStatus.METHOD_NOT_ALLOWED,
				"Méthode non autorisée",
				"Méthode HTTP non autorisée pour cette ressource.",
				ProblemDetails.instanceOf(request));
		return problemObjectResponse(problem, headers, HttpStatus.METHOD_NOT_ALLOWED);
	}

	@Override
	protected ResponseEntity<Object> handleHttpMediaTypeNotSupported(
			HttpMediaTypeNotSupportedException ex,
			HttpHeaders headers,
			HttpStatusCode status,
			WebRequest request) {
		ProblemDetail problem = ProblemDetails.of(
				ErrorCode.VALIDATION,
				HttpStatus.UNSUPPORTED_MEDIA_TYPE,
				"Type de média non pris en charge",
				"Le format de la requête n'est pas pris en charge.",
				ProblemDetails.instanceOf(request));
		return problemObjectResponse(problem, headers, HttpStatus.UNSUPPORTED_MEDIA_TYPE);
	}

	@Override
	protected ResponseEntity<Object> handleHttpMediaTypeNotAcceptable(
			HttpMediaTypeNotAcceptableException ex,
			HttpHeaders headers,
			HttpStatusCode status,
			WebRequest request) {
		ProblemDetail problem = ProblemDetails.of(
				ErrorCode.VALIDATION,
				HttpStatus.NOT_ACCEPTABLE,
				"Format de réponse non acceptable",
				"Aucun format de réponse compatible n'a pu être produit.",
				ProblemDetails.instanceOf(request));
		return problemObjectResponse(problem, headers, HttpStatus.NOT_ACCEPTABLE);
	}

	@Override
	protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
			MaxUploadSizeExceededException ex,
			HttpHeaders headers,
			HttpStatusCode status,
			WebRequest request) {
		ProblemDetail problem = ProblemDetails.of(
				ErrorCode.VALIDATION,
				HttpStatus.CONTENT_TOO_LARGE,
				"Contenu trop volumineux",
				"La taille de la requête dépasse la limite autorisée.",
				ProblemDetails.instanceOf(request));
		return problemObjectResponse(problem, headers, HttpStatus.CONTENT_TOO_LARGE);
	}

	@Override
	protected ResponseEntity<Object> handleErrorResponseException(
			ErrorResponseException ex,
			HttpHeaders headers,
			HttpStatusCode status,
			WebRequest request) {
		if (status.is5xxServerError()) {
			logUnexpected(ex, extractServletRequest(request));
			ProblemDetail problem = ProblemDetails.of(
					ErrorCode.INTERNAL,
					HttpStatus.INTERNAL_SERVER_ERROR,
					ErrorCode.INTERNAL.title(),
					ErrorCode.INTERNAL.defaultMessage(),
					ProblemDetails.instanceOf(request));
			return problemObjectResponse(problem, headers, HttpStatus.INTERNAL_SERVER_ERROR);
		}

		ProblemDetail body = ex.getBody();
		ErrorCode code = resolveErrorCode(body, status);
		String message = resolveUserMessage(body, code);
		String title = (body.getTitle() != null && !body.getTitle().isBlank()) ? body.getTitle() : code.title();
		URI instance = (body.getInstance() != null) ? body.getInstance() : ProblemDetails.instanceOf(request);

		ProblemDetail normalized = ProblemDetails.of(code, status, title, message, instance);
		if (body.getType() != null && !"about:blank".equals(body.getType().toString())) {
			normalized.setType(body.getType());
		}
		if (body.getProperties() != null) {
			for (Map.Entry<String, Object> entry : body.getProperties().entrySet()) {
				String key = entry.getKey();
				if (!ProblemDetails.CODE_PROPERTY.equals(key) && !ProblemDetails.MESSAGE_PROPERTY.equals(key)) {
					normalized.setProperty(key, entry.getValue());
				}
			}
		}
		return problemObjectResponse(normalized, headers, status);
	}

	@Override
	protected ResponseEntity<Object> handleExceptionInternal(
			Exception ex,
			@Nullable Object body,
			HttpHeaders headers,
			HttpStatusCode statusCode,
			WebRequest request) {
		if (statusCode.is5xxServerError()) {
			logUnexpected(ex, extractServletRequest(request));
			ProblemDetail problem = ProblemDetails.of(
					ErrorCode.INTERNAL,
					HttpStatus.INTERNAL_SERVER_ERROR,
					ErrorCode.INTERNAL.title(),
					ErrorCode.INTERNAL.defaultMessage(),
					ProblemDetails.instanceOf(request));
			return problemObjectResponse(problem, headers, HttpStatus.INTERNAL_SERVER_ERROR);
		}

		ErrorCode code = ProblemDetails.defaultCodeFor(statusCode);
		ProblemDetail problem = ProblemDetails.of(
				code,
				statusCode,
				code.title(),
				code.defaultMessage(),
				ProblemDetails.instanceOf(request));
		return problemObjectResponse(problem, headers, statusCode);
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
		logUnexpected(ex, request);
		return problemResponse(
				ErrorCode.INTERNAL,
				HttpStatus.INTERNAL_SERVER_ERROR,
				ErrorCode.INTERNAL.defaultMessage(),
				ProblemDetails.instanceOf(request));
	}

	private ResponseEntity<ProblemDetail> problemResponse(
			ErrorCode code,
			HttpStatusCode status,
			String message,
			@Nullable URI instance) {
		ProblemDetail problem = ProblemDetails.of(code, status, code.title(), message, instance);
		return ResponseEntity.status(status)
			.contentType(MediaType.APPLICATION_PROBLEM_JSON)
			.body(problem);
	}

	private ResponseEntity<Object> problemObjectResponse(
			ProblemDetail problem,
			HttpHeaders sourceHeaders,
			HttpStatusCode status) {
		HttpHeaders headers = new HttpHeaders();
		headers.putAll(sourceHeaders);
		headers.setContentType(MediaType.APPLICATION_PROBLEM_JSON);
		return new ResponseEntity<>(problem, headers, status);
	}

	private void logUnexpected(Exception ex, @Nullable HttpServletRequest request) {
		String requestId = resolveRequestId(request);
		String method = (request != null) ? request.getMethod() : "-";
		String uri = (request != null) ? request.getRequestURI() : "-";
		log.error("Erreur interne non gérée [requestId={}, method={}, uri={}]", requestId, method, uri, ex);
	}

	private String resolveRequestId(@Nullable HttpServletRequest request) {
		String mdcRequestId = MDC.get(REQUEST_ID_MDC_KEY);
		if (mdcRequestId != null && !mdcRequestId.isBlank()) {
			return mdcRequestId;
		}
		if (request != null) {
			String headerRequestId = request.getHeader(REQUEST_ID_HEADER);
			if (headerRequestId != null && !headerRequestId.isBlank()) {
				return headerRequestId;
			}
		}
		return UUID.randomUUID().toString();
	}

	private @Nullable HttpServletRequest extractServletRequest(WebRequest request) {
		if (request instanceof ServletWebRequest servletWebRequest) {
			return servletWebRequest.getRequest();
		}
		return null;
	}

	private FieldValidationError toFieldValidationError(ConstraintViolation<?> violation) {
		String field = extractFieldName(violation.getPropertyPath());
		String message = (violation.getMessage() != null && !violation.getMessage().isBlank())
				? violation.getMessage()
				: "Valeur invalide";
		return new FieldValidationError(field, message);
	}

	private String extractFieldName(Path propertyPath) {
		List<String> propertySegments = new ArrayList<>();
		String parameterName = null;
		String lastSegment = null;
		for (Path.Node node : propertyPath) {
			String name = node.getName();
			if (name == null || name.isBlank()) {
				continue;
			}
			lastSegment = name;
			if (node.getKind() == ElementKind.PROPERTY) {
				propertySegments.add(name);
			}
			else if (node.getKind() == ElementKind.PARAMETER) {
				parameterName = name;
			}
		}
		if (!propertySegments.isEmpty()) {
			return String.join(".", propertySegments);
		}
		if (parameterName != null) {
			return parameterName;
		}
		return (lastSegment != null) ? lastSegment : "request";
	}

	private String resolveParameterName(MethodParameter parameter) {
		RequestParam requestParam = parameter.getParameterAnnotation(RequestParam.class);
		if (requestParam != null) {
			String name = !requestParam.name().isBlank() ? requestParam.name() : requestParam.value();
			if (!name.isBlank()) {
				return name;
			}
		}
		PathVariable pathVariable = parameter.getParameterAnnotation(PathVariable.class);
		if (pathVariable != null) {
			String name = !pathVariable.name().isBlank() ? pathVariable.name() : pathVariable.value();
			if (!name.isBlank()) {
				return name;
			}
		}
		RequestHeader requestHeader = parameter.getParameterAnnotation(RequestHeader.class);
		if (requestHeader != null) {
			String name = !requestHeader.name().isBlank() ? requestHeader.name() : requestHeader.value();
			if (!name.isBlank()) {
				return name;
			}
		}
		CookieValue cookieValue = parameter.getParameterAnnotation(CookieValue.class);
		if (cookieValue != null) {
			String name = !cookieValue.name().isBlank() ? cookieValue.name() : cookieValue.value();
			if (!name.isBlank()) {
				return name;
			}
		}
		String parameterName = parameter.getParameterName();
		if (parameterName != null && !parameterName.isBlank()) {
			return parameterName;
		}
		return "arg" + parameter.getParameterIndex();
	}

	private String resolveMessage(MessageSourceResolvable resolvable) {
		String defaultMessage = resolvable.getDefaultMessage();
		if (defaultMessage != null && !defaultMessage.isBlank()) {
			return defaultMessage;
		}
		return "Valeur invalide";
	}

	private ErrorCode resolveErrorCode(ProblemDetail body, HttpStatusCode status) {
		Map<String, Object> properties = body.getProperties();
		if (properties != null && properties.get(ProblemDetails.CODE_PROPERTY) instanceof String rawCode) {
			try {
				return ErrorCode.valueOf(rawCode);
			}
			catch (IllegalArgumentException ignored) {
			}
		}
		return ProblemDetails.defaultCodeFor(status);
	}

	private String resolveUserMessage(ProblemDetail body, ErrorCode code) {
		Map<String, Object> properties = body.getProperties();
		if (properties != null && properties.get(ProblemDetails.MESSAGE_PROPERTY) instanceof String rawMessage
				&& !rawMessage.isBlank()) {
			return rawMessage;
		}
		if (body.getDetail() != null && !body.getDetail().isBlank()) {
			return body.getDetail();
		}
		return code.defaultMessage();
	}

}
