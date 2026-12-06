/**
 * Erreurs renvoyées par l'API au format ProblemDetail (RFC 9457) enrichi par `ApiExceptionHandler` :
 * `{ type, title, status, detail, instance, code, message, errors? }`.
 */

/** Codes de `fr.evalio.backend.common.error.ErrorCode`. Les codes inconnus restent acceptés (`string`). */
export type ApiErrorCode =
  | 'VALIDATION'
  | 'NOT_FOUND'
  | 'CONFLICT'
  | 'UNAUTHENTICATED'
  | 'FORBIDDEN'
  | 'STUDENT_NOT_FOUND'
  | 'CSRF'
  | 'RATE_LIMITED'
  | 'SYNC_RUNNING'
  | 'INVALID_REDIRECT'
  | 'INTERNAL'
  | 'NETWORK'
  | 'API_ERROR'

export interface FieldValidationError {
  field: string
  message: string
}

export interface ProblemDetail {
  type?: string
  title?: string
  status?: number
  detail?: string
  instance?: string
  code?: string
  message?: string
  errors?: FieldValidationError[]
}

export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly title: string | undefined
  readonly fieldErrors: FieldValidationError[]

  constructor(
    status: number,
    message: string,
    code: string = 'API_ERROR',
    options: { title?: string; fieldErrors?: FieldValidationError[]; cause?: unknown } = {},
  ) {
    super(message, options.cause === undefined ? undefined : { cause: options.cause })
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.title = options.title
    this.fieldErrors = options.fieldErrors ?? []
  }
}

function stringField(body: Record<string, unknown>, field: string): string | undefined {
  const value = body[field]
  return typeof value === 'string' && value.length > 0 ? value : undefined
}

function fieldErrors(body: Record<string, unknown>): FieldValidationError[] {
  const raw = body.errors
  if (!Array.isArray(raw)) return []
  return raw.flatMap((item) => {
    if (item && typeof item === 'object') {
      const record = item as Record<string, unknown>
      if (typeof record.field === 'string') {
        return [{ field: record.field, message: String(record.message ?? '') }]
      }
    }
    return []
  })
}

const DEFAULT_CODES: Record<number, ApiErrorCode> = {
  400: 'VALIDATION',
  401: 'UNAUTHENTICATED',
  403: 'FORBIDDEN',
  404: 'NOT_FOUND',
  409: 'CONFLICT',
  429: 'RATE_LIMITED',
}

/** Construit une `ApiError` à partir d'une réponse non 2xx et de son corps (déjà décodé). */
export function apiErrorFromResponse(status: number, statusText: string, body: unknown): ApiError {
  const fallbackCode = DEFAULT_CODES[status] ?? (status >= 500 ? 'INTERNAL' : 'API_ERROR')
  if (body && typeof body === 'object' && !Array.isArray(body)) {
    const record = body as Record<string, unknown>
    const message =
      stringField(record, 'message') ?? stringField(record, 'detail') ?? statusText ?? 'Erreur'
    return new ApiError(status, message, stringField(record, 'code') ?? fallbackCode, {
      title: stringField(record, 'title'),
      fieldErrors: fieldErrors(record),
    })
  }
  return new ApiError(status, statusText || `Erreur HTTP ${status}`, fallbackCode)
}

export function isApiError(error: unknown): error is ApiError {
  return error instanceof ApiError
}

export function isUnauthorized(error: unknown): boolean {
  return isApiError(error) && error.status === 401
}

export function isNotFound(error: unknown): boolean {
  return isApiError(error) && error.status === 404 && error.code !== 'STUDENT_NOT_FOUND'
}

/**
 * Compte CAS valide mais sans étudiant ScoDoc rattaché. Le backend renvoie le code `STUDENT_NOT_FOUND`
 * (404 dans `ErrorCode`, 403 dans le texte de VEN-283) : on se fie au code, pas au statut.
 */
export function isStudentNotFound(error: unknown): boolean {
  return isApiError(error) && error.code === 'STUDENT_NOT_FOUND'
}

export function isNetworkError(error: unknown): boolean {
  return isApiError(error) && error.code === 'NETWORK'
}
