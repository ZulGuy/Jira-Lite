import {Component} from "@angular/core";
import {AuthService} from "../../services/auth.service";
import {Router, RouterLink} from "@angular/router";
import {FormsModule} from "@angular/forms";
import {CommonModule} from "@angular/common";
import Swal from "sweetalert2";
import {isHandledByCaller, userMessage} from "../../services/http-error";

@Component({
  standalone: true,
  selector: 'app-register',
  templateUrl: './register.component.html',
  styleUrls: ['./register.component.scss'],
  imports: [FormsModule, CommonModule, RouterLink]
})
export class RegisterComponent {
  form = {
    email: '',
    password: ''
  };

  constructor(private authService: AuthService, private router: Router) {}

  submit() {
    this.authService.register(this.form).subscribe({
      next: () => {
        Swal.fire({text: 'Registered!', icon: 'success'});
        setTimeout(() => this.router.navigate(['/login']), 100); // ← тестова затримка
      },
      error: err => {
        // The error interceptor has already shown a toast for everything else.
        if (!isHandledByCaller(err)) {
          return;
        }
        Swal.fire({text: userMessage(err, 'Registration failed'), icon: 'error'});
      }
    });
  }
}
