import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { errorMessage, isHandledByCaller, SKIP_ERROR_TOAST } from './http-error';
import { NotificationService } from './notification.service';

export const errorInterceptor: HttpInterceptorFn = (req, next) => {
  const notifications = inject(NotificationService);
  return next(req).pipe(
    catchError((err: HttpErrorResponse) => {
      if (!req.context.get(SKIP_ERROR_TOAST) && !isHandledByCaller(err)) {
        notifications.error(errorMessage(err));
      }
      return throwError(() => err);
    })
  );
};
