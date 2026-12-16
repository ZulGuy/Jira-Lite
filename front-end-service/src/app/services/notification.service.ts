import { Injectable } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import Swal from 'sweetalert2';
import { errorMessage, isHandledByCaller } from './http-error';

const DUPLICATE_WINDOW_MS = 4000;

@Injectable({ providedIn: 'root' })
export class NotificationService {
  private lastMessage: string | null = null;
  private lastShownAt = 0;

  // Parallel requests failing for one reason (for example an expired session) produce one toast, not a stack.
  error(message: string): void {
    const now = Date.now();
    if (message === this.lastMessage && now - this.lastShownAt < DUPLICATE_WINDOW_MS) {
      return;
    }
    this.lastMessage = message;
    this.lastShownAt = now;
    this.toast(message, 'error');
  }

  // Reports a failure the error interceptor left to the caller (400, 401, 409, 422).
  callerError(err: HttpErrorResponse): void {
    if (isHandledByCaller(err)) {
      this.error(errorMessage(err));
    }
  }

  private toast(title: string, icon: 'error' | 'success' | 'info'): void {
    Swal.fire({
      toast: true,
      position: 'top-end',
      icon,
      title,
      showConfirmButton: false,
      timer: 4000,
      timerProgressBar: true
    });
  }
}
