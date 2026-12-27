// login.component.ts
import { Component, inject } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { errorMessage, userMessage } from '../../services/http-error';
import { NotificationService } from '../../services/notification.service';
import { AuthService } from '../../services/auth.service';
import { Router, RouterLink } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { CommonModule } from '@angular/common';
import Swal from 'sweetalert2'

@Component({
  standalone: true,
  selector: 'app-login',
  templateUrl: './login.component.html',
  styleUrls: ['./login.component.scss'],
  imports: [FormsModule, CommonModule, RouterLink],
})
export class LoginComponent {
  username = '';
  password = '';
  error: string | null = null;
  loginFailed = false;

  private notifications = inject(NotificationService);

  constructor(private auth: AuthService, private router: Router) {}

  login() {
    localStorage.setItem('tenantId', 'public');

    this.auth.login({email: this.username, password: this.password}).subscribe({
      next: () => {
        this.auth.redirectUrl = null;
        localStorage.removeItem('recentProject');
        window.location.href = '/';
      },
      error: (err: HttpErrorResponse) => {
        if ([400, 401, 403].includes(err.status)) {
          this.loginFailed = true;
          const fallback = 'Sign-in failed. Check your email and password.';
          // A 400 names the rule the input broke, for example a password that is now too short.
          Swal.fire({text: err.status === 400 ? userMessage(err, fallback) : fallback, icon: 'error'});
        } else {
          this.notifications.error(errorMessage(err));
        }
      }
    });
  }
}
