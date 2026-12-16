import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { of, throwError } from 'rxjs';
import { AuthService } from './auth.service';
import { ProjectUserService } from './project-user.service';
import { environment } from '../../environments/environment';
import { SKIP_ERROR_TOAST } from './http-error';

function jwtWith(payload: object): string {
  return `header.${btoa(JSON.stringify(payload))}.signature`;
}

describe('AuthService', () => {
  let service: AuthService;
  let httpMock: HttpTestingController;
  let projectUsers: jasmine.SpyObj<ProjectUserService>;

  beforeEach(() => {
    localStorage.clear();
    projectUsers = jasmine.createSpyObj('ProjectUserService', ['getProjectUsers']);
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ProjectUserService, useValue: projectUsers }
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

    it('is false when the request fails', () => {
      let result: boolean | undefined;
      service.isAuthenticated().subscribe(r => (result = r));
      httpMock.expectOne(`${environment.apiUrl}/api/users/current`)
        .flush(null, { status: 401, statusText: 'Unauthorized' });
      expect(result).toBeFalse();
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

    it('denies when the project users cannot be loaded', done => {
      service.setCurrentUser(user('ROLE_USER'));
      projectUsers.getProjectUsers.and.returnValue(throwError(() => new Error('boom')));
      service.canEditTask(1).subscribe(ok => {
        expect(ok).toBeFalse();
        done();
      });
    });
  });
});
