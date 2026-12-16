import { Injectable } from '@angular/core';
import Swal from 'sweetalert2';

@Injectable({ providedIn: 'root' })
export class NotificationService {
  error(message: string): void {
    this.toast(message, 'error');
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
