import { HttpErrorResponse } from '@angular/common/http';

/** RFC 7807 body produced by the backend's GlobalExceptionHandler. */
export interface ProblemDetail {
  status: number;
  title?: string;
  detail?: string;
  /** field -> message, for validation errors */
  errors?: Record<string, string>;
}

export function problemOf(err: unknown): ProblemDetail | null {
  if (err instanceof HttpErrorResponse && err.error && typeof err.error === 'object') {
    return err.error as ProblemDetail;
  }
  return null;
}

/** A sentence that can be shown to the user for any HTTP failure. */
export function errorMessage(err: unknown, fallback = 'Something went wrong. Please try again.'): string {
  if (err instanceof HttpErrorResponse && err.status === 0) {
    return 'Cannot reach the server. Check your connection and try again.';
  }
  return problemOf(err)?.detail ?? fallback;
}
