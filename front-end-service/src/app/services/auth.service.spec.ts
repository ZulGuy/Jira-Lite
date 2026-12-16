import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { of, throwError } from 'rxjs';
import { AuthService } from './auth.service';
import { ProjectUserService } from './project-user.service';
import { environment } from '../../environments/environment';
import { SKIP_ERROR_TOAST } from './http-error';
import { NotificationService } from './notification.service';
import { HttpErrorResponse } from '@angular/common/http';

function jwtWith(payload: object): string {
  return `header.${btoa(JSON.stringify(payload))}.signature`;
}

describe('AuthService', () => {
  let service: AuthService;
  let httpMock: HttpTestingController;
  let projectUsers: jasmine.SpyObj<ProjectUserService>;
  let notifications: jasmine.SpyObj<NotificationService>;

  beforeEach(() => {
    localStorage.clear();
    projectUsers = jasmine.createSpyObj('ProjectUserService', ['getProjectUsers']);
    notifications = jasmine.createSpyObj('NotificationService', ['error']);
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ProjectUserService, useValue: projectUsers },
        { provide: NotificationService, useValue: notifications }
      ]
    });
    service = TestBed.inject(AuthService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
    localStorage.clear();
  });

  describe('login', () => {
    it('stores the tenant id taken from the JWT payload', () => {
      service.login({ email: 'a@b.c', password: 'x' }).subscribe();
      httpMock.expectOne(`${environment.apiUrl}/api/auth/login`)
        .flush({ token: jwtWith({ tennantId: 'acme' }) });
      expect(localStorage.getItem('tenantId')).toBe('acme');
    });

    it('falls back to the public tenant when the token has none', () => {
      service.login({ email: 'a@b.c', password: 'x' }).subscribe();
      httpMock.expectOne(`${environment.apiUrl}/api/auth/login`)
        .flush({ token: jwtWith({}) });
      expect(localStorage.getItem('tenantId')).toBe('public');
    });
  });

  describe('error toast opt-out', () => {
    it('login and logout mark their requests with SKIP_ERROR_TOAST', () => {
      service.login({ email: 'a@b.c', password: 'x' }).subscribe({ error: () => undefined });
      const login = httpMock.expectOne(`${environment.apiUrl}/api/auth/login`);
      expect(login.request.context.get(SKIP_ERROR_TOAST)).toBeTrue();
      login.flush(null, { status: 401, statusText: 'Unauthorized' });

      service.logout().subscribe();
      const logout = httpMock.expectOne(`${environment.apiUrl}/api/auth/logout`);
      expect(logout.request.context.get(SKIP_ERROR_TOAST)).toBeTrue();
      logout.flush(null);
    });
  });

  describe('switchTenant', () => {
    it('stores the tenant name parsed from the response message', () => {
      service.switchTenant().subscribe();
      httpMock.expectOne(`${environment.apiUrl}/api/auth/switch-tenant`)
        .flush('Tenant switched to acme', { headers: { 'Content-Type': 'text/plain' } });
      expect(localStorage.getItem('tenantId')).toBe('acme');
    });
  });

  describe('isAuthenticated', () => {
    it('is true and remembers the user when the server returns the current user', () => {
      let result: boolean | undefined;
      service.isAuthenticated().subscribe(r => (result = r));
      httpMock.expectOne(`${environment.apiUrl}/api/users/current`)
        .flush({ id: 1, email: 'a@b.c', role: 'ROLE_ADMIN' });
      expect(result).toBeTrue();
      expect(service.getCurrentUser()?.id).toBe(1);
      expect(service.isSystemAdmin()).toBeTrue();
    });

    it('marks the probe request so the error toast is skipped', () => {
      service.isAuthenticated().subscribe();
      const req = httpMock.expectOne(`${environment.apiUrl}/api/users/current`);
      expect(req.request.context.get(SKIP_ERROR_TOAST)).toBeTrue();
      req.flush({ id: 1 });
    });

    it('is false without a message when the session is missing (401)', () => {
      let result: boolean | undefined;
      service.isAuthenticated().subscribe(r => (result = r));
      httpMock.expectOne(`${environment.apiUrl}/api/users/current`)
        .flush(null, { status: 401, statusText: 'Unauthorized' });
      expect(result).toBeFalse();
      expect(notifications.error).not.toHaveBeenCalled();
    });

    it('is false but tells the user when the server is down (500)', () => {
      let result: boolean | undefined;
      service.isAuthenticated().subscribe(r => (result = r));
      httpMock.expectOne(`${environment.apiUrl}/api/users/current`)
        .flush(null, { status: 500, statusText: 'Server Error' });
      expect(result).toBeFalse();
      expect(notifications.error).toHaveBeenCalledOnceWith('Server error. Please try again later');
    });
  });

  describe('canEditTask', () => {
    const user = (role: string) => ({ id: 5, role } as any);

    it('lets a system admin edit without asking the project', done => {
      service.setCurrentUser(user('ROLE_ADMIN'));
      service.canEditTask(1).subscribe(ok => {
        expect(ok).toBeTrue();
        expect(projectUsers.getProjectUsers).not.toHaveBeenCalled();
        done();
      });
    });

    it('lets a project EDITOR edit', done => {
      service.setCurrentUser(user('ROLE_USER'));
      projectUsers.getProjectUsers.and.returnValue(of([{ id: 5, roles: ['EDITOR'] }] as any));
      service.canEditTask(1).subscribe(ok => {
        expect(ok).toBeTrue();
        expect(projectUsers.getProjectUsers).toHaveBeenCalledWith(1, true);
        done();
      });
    });

    it('denies a project VIEWER', done => {
      service.setCurrentUser(user('ROLE_USER'));
      projectUsers.getProjectUsers.and.returnValue(of([{ id: 5, roles: ['VIEWER'] }] as any));
      service.canEditTask(1).subscribe(ok => {
        expect(ok).toBeFalse();
        done();
      });
    });

    it('denies a user who is not in the project', done => {
      service.setCurrentUser(user('ROLE_USER'));
      projectUsers.getProjectUsers.and.returnValue(of([{ id: 99, roles: ['ADMIN'] }] as any));
      service.canEditTask(1).subscribe(ok => {
        expect(ok).toBeFalse();
        done();
      });
    });

    it('denies silently when the project answers 403', done => {
      service.setCurrentUser(user('ROLE_USER'));
      projectUsers.getProjectUsers.and.returnValue(
        throwError(() => new HttpErrorResponse({ status: 403 })));
      service.canEditTask(1).subscribe(ok => {
        expect(ok).toBeFalse();
        expect(notifications.error).not.toHaveBeenCalled();
        done();
      });
    });

    it('denies but tells the user when the project users cannot be loaded (500)', done => {
      service.setCurrentUser(user('ROLE_USER'));
      projectUsers.getProjectUsers.and.returnValue(
        throwError(() => new HttpErrorResponse({ status: 500 })));
      service.canEditTask(1).subscribe(ok => {
        expect(ok).toBeFalse();
        expect(notifications.error).toHaveBeenCalledTimes(1);
        done();
      });
    });
  });
});
