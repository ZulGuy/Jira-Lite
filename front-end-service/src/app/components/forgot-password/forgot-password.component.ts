import { Component } from '@angular/core';
import { isHandledByCaller, userMessage } from '../../services/http-error';
import { AuthService } from '../../services/auth.service';
import { FormsModule } from '@angular/forms';
import { CommonModule } from '@angular/common';
import {RouterLink} from "@angular/router";

@Component({
  standalone: true,
  selector: 'app-forgot-password',
  templateUrl: './forgot-password.component.html',
  styleUrls: ['./forgot-password.component.scss'],
  imports: [FormsModule, CommonModule, RouterLink]
})
export class ForgotPasswordComponent {
  email = '';
  success = false;
  error = '';

  constructor(private authService: AuthService) {}

  submit() {
    this.authService.forgotPassword(this.email).subscribe({
      next: () => this.success = true,
      error: err => {
        if (isHandledByCaller(err)) {
          this.error = userMessage(err, 'Something went wrong. Please try again.');
        }
      }
    });
  }
}
