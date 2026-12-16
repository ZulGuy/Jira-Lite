import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { NotificationService } from './notification.service';

// Statuses the calling component handles itself (invalid credentials, form validation, conflicts).
const HANDLED_BY_CALLER = new Set([400, 401, 409, 422]);

export function isHandledByCaller(err: HttpErrorResponse): boolean {
  return HANDLED_BY_CALLER.has(err.status);
}

export function errorMessage(err: HttpErrorResponse): string {
  switch (err.status) {
    case 0:
      return 'Немає зʼєднання з сервером';
    case 403:
      return 'Недостатньо прав для цієї дії';
    case 404:
      return 'Ресурс не знайдено';
    default:
      if (err.status >= 500) {
        return 'Помилка сервера. Спробуйте пізніше';
      }
      return backendMessage(err) ?? 'Сталась помилка';
  }
}

function backendMessage(err: HttpErrorResponse): string | null {
  const body = err.error;
  if (typeof body === 'string' && body.length > 0) {
    return body;
  }
  return typeof body?.message === 'string' ? body.message : null;
}

export const errorInterceptor: HttpInterceptorFn = (req, next) => {
  const notifications = inject(NotificationService);
  return next(req).pipe(
    catchError((err: HttpErrorResponse) => {
      if (!isHandledByCaller(err)) {
        notifications.error(errorMessage(err));
      }
      return throwError(() => err);
    })
  );
};
