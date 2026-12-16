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
      return 'Немає зʼєднання з сервером';
    case 401:
      return 'Сесію завершено. Увійдіть знову';
    case 403:
      return 'Недостатньо прав для цієї дії';
    case 404:
      return 'Ресурс не знайдено';
    default:
      if (err.status >= 500) {
        return 'Помилка сервера. Спробуйте пізніше';
      }
      return userMessage(err, 'Сталась помилка');
  }
}

// Message the backend sent for this error, or the fallback. Never prints the raw body, which may be an object or array.
export function userMessage(err: HttpErrorResponse, fallback: string): string {
  return backendMessage(err) ?? fallback;
}

function backendMessage(err: HttpErrorResponse): string | null {
  const body = err.error;
  if (typeof body === 'string' && body.length > 0) {
    return body;
  }
  return typeof body?.message === 'string' ? body.message : null;
}
