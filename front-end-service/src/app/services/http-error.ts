import { HttpContextToken, HttpErrorResponse } from '@angular/common/http';

// Set on a request whose failure the caller treats as an expected outcome (for example a session probe).
export const SKIP_ERROR_TOAST = new HttpContextToken<boolean>(() => false);

// Statuses the calling component reports itself (form validation, conflicts).
const HANDLED_BY_CALLER = new Set([400, 409, 422]);

// True when the error interceptor stays silent and the caller is expected to report the failure.
// Only requests that change data are left to callers: a failed GET (page or list load) has no form
// to show the message in, so the interceptor always reports it.
export function isHandledByCaller(err: HttpErrorResponse, method = 'POST'): boolean {
  return method !== 'GET' && method !== 'HEAD' && HANDLED_BY_CALLER.has(err.status);
}

export function errorMessage(err: HttpErrorResponse): string {
  switch (err.status) {
    case 0:
      return 'No connection to the server';
    case 401:
      return 'Your session has ended. Please sign in again';
    case 403:
      return 'You do not have permission to do this';
    case 404:
      return 'Resource not found';
    default:
      if (err.status >= 500) {
        return 'Server error. Please try again later';
      }
      return userMessage(err, 'Something went wrong');
  }
}

// Message the backend sent for this error, or the fallback. Never prints the raw body, which may be an object or array.
export function userMessage(err: HttpErrorResponse, fallback: string): string {
  return backendMessage(err) ?? fallback;
}

function backendMessage(err: HttpErrorResponse): string | null {
  const body = typeof err.error === 'string' ? parseBody(err.error) : err.error;
  if (typeof body === 'string' && body.length > 0) {
    return body;
  }
  return typeof body?.message === 'string' ? body.message : null;
}

// Requests with responseType 'text' get a JSON error body as a string.
function parseBody(text: string): any {
  try {
    const parsed = JSON.parse(text);
    return typeof parsed === 'object' ? parsed : text;
  } catch {
    return text;
  }
}
