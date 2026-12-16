import { inject, Injectable } from '@angular/core';
import { HttpClient, HttpContext, HttpErrorResponse } from '@angular/common/http';
import { errorMessage, SKIP_ERROR_TOAST } from './http-error';
import { NotificationService } from './notification.service';
import { environment } from '../../environments/environment';
import {Observable, of} from 'rxjs';
import {catchError, map, tap} from "rxjs/operators";
import {ProjectUserDTO, UserDTO} from "../types/api.types";
import {ProjectUserService} from "./project-user.service";

@Injectable({ providedIn: 'root' })
export class AuthService {
  private api = `${environment.apiUrl}/api/auth`;
  public redirectUrl: string | null = null;
  private user: UserDTO & { role: string } | null = null;
  projectUsers: ProjectUserDTO[] = null;
  private notifications = inject(NotificationService);

  constructor(private http: HttpClient, private projectUserService: ProjectUserService) {}

  setCurrentUser(user: UserDTO & { role: string }) {
    this.user = user;
  }

  getCurrentUser() {
    return this.user;
  }

  login(credentials: { email: string, password: string }): Observable<any> {
    // The login form reports failures itself: a 401 here means wrong credentials, not an expired session.
    return this.http.post<{ token: string }>(`${this.api}/login`, credentials, {
      context: new HttpContext().set(SKIP_ERROR_TOAST, true)
    }).pipe(
      tap(response => {
        const payload = JSON.parse(atob(response.token.split('.')[1]));
        localStorage.setItem('tenantId', payload.tennantId || 'public');
      })
    );
  }

  logout(): Observable<any> {
    // Logout always ends on the login page, so a failed request is not worth a toast.
    return this.http.post(`${this.api}/logout`, {}, {
      context: new HttpContext().set(SKIP_ERROR_TOAST, true)
    });
  }

  register(data: { email: string, password: string }): Observable<any> {
    return this.http.post(`${this.api}/register`, data, {
      responseType: 'text'
    });
  }

  switchTenant(): Observable<string> {
    return this.http.get(`${this.api}/switch-tenant`, {
      responseType: 'text'
    }).pipe(
      tap(msg => {
        const match = msg.match(/Tenant switched to (.+)$/);
        if (match) localStorage.setItem('tenantId', match[1].trim());
      })
    );
  }

  isAuthenticated(): Observable<any> {
    return this.http.get<UserDTO>(`${environment.apiUrl}/api/users/current`, {
      context: new HttpContext().set(SKIP_ERROR_TOAST, true)
    }).pipe(
      tap(user => this.setCurrentUser(user)), // the role could be read from the token claims instead
      map(() => true),
      catchError(err => this.falseUnlessOutage(err))
    );
  }

  isSystemAdmin(): boolean {
    return this.user?.role === 'ROLE_ADMIN';
  }

  canEditTask(projectId: number): Observable<boolean> {
    if (this.user?.role === 'ROLE_ADMIN') {
      return of(true);
    }

    return this.projectUserService.getProjectUsers(projectId, true).pipe(
      map(users => {
        const currentUser = this.user;
        const current = users.find(u => u.id === currentUser?.id);
        return !!current && (current.roles.includes('ADMIN') || current.roles.includes('EDITOR'));
      }),
      catchError(err => this.falseUnlessOutage(err))
    );
  }

  // 401 and 403 are expected answers for these probes. Anything else (network, 5xx) is an outage
  // and must not look like a logout or a read-only project, so tell the user.
  private falseUnlessOutage(err: HttpErrorResponse): Observable<boolean> {
    if (err.status !== 401 && err.status !== 403) {
      this.notifications.error(errorMessage(err));
    }
    return of(false);
  }

  forgotPassword(email: string): Observable<void> {
    return this.http.post<void>(`${this.api}/forgot-password`, { email });
  }

  resetPassword(token: string, newPassword: string): Observable<void> {
    return this.http.post<void>(`${this.api}/reset-password`, { token, newPassword });
  }


}
