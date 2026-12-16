import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { isAuthRoute } from '../auth-routes';
import { catchError, throwError } from 'rxjs';
import { errorMessage, isHandledByCaller, SKIP_ERROR_TOAST } from './http-error';
import { NotificationService } from './notification.service';

export const errorInterceptor: HttpInterceptorFn = (req, next) => {
  const notifications = inject(NotificationService);
  const router = inject(Router);
  return next(req).pipe(
    catchError((err: HttpErrorResponse) => {
      if (!req.context.get(SKIP_ERROR_TOAST) && !isHandledByCaller(err, req.method)) {
        notifications.error(errorMessage(err));
        // An expired session leaves a dead page behind; send the user to the login form.
        if (err.status === 401 && !isAuthRoute(router.url)) {
          router.navigate(['/login']);
        }
      }
      return throwError(() => err);
    })
  );
};
