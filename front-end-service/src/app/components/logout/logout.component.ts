import { Component, inject, OnInit } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { NotificationService } from '../../services/notification.service';
import {AuthService} from "../../services/auth.service";
import {Router} from "@angular/router";
import {CommonModule} from "@angular/common";

@Component({
  standalone: true,
  selector: 'app-logout',
  templateUrl: './logout.component.html',
  styleUrls: ['./logout.component.scss'],
  imports: [CommonModule]
})
export class LogoutComponent implements OnInit {

  private notifications = inject(NotificationService);

  constructor(private authService: AuthService, private router: Router) { }

  ngOnInit(): void {
    this.authService.logout().subscribe({
      next: () => {
        localStorage.removeItem('recentProject');
        localStorage.removeItem('tenantId');
        this.router.navigate(['/login']);
      },
      error: (err: HttpErrorResponse) => {
        // The user is sent to /login either way, but a failed request may leave the server session alive.
        if (err.status !== 401) {
          this.notifications.error('Could not end the session on the server');
        }
        localStorage.removeItem('recentProject');
        localStorage.removeItem('tenantId');
        this.router.navigate(['/login']);
      }
    });
  }

}
