import { TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { Router } from '@angular/router';
import { of, throwError } from 'rxjs';
import { LogoutComponent } from './logout.component';
import { AuthService } from '../../services/auth.service';
import { NotificationService } from '../../services/notification.service';

describe('LogoutComponent', () => {
  let auth: jasmine.SpyObj<AuthService>;
  let router: jasmine.SpyObj<Router>;
  let notifications: jasmine.SpyObj<NotificationService>;

  function create() {
    const fixture = TestBed.createComponent(LogoutComponent);
    fixture.detectChanges();
    return fixture;
  }

  beforeEach(async () => {
    auth = jasmine.createSpyObj('AuthService', ['logout']);
    router = jasmine.createSpyObj('Router', ['navigate']);
    notifications = jasmine.createSpyObj('NotificationService', ['error']);
    localStorage.setItem('tenantId', 'acme');
    await TestBed.configureTestingModule({
      imports: [LogoutComponent],
      providers: [
        { provide: AuthService, useValue: auth },
        { provide: Router, useValue: router },
        { provide: NotificationService, useValue: notifications }
      ]
    }).compileComponents();
  });

  afterEach(() => localStorage.clear());

  it('clears local state and goes to /login on success without a warning', () => {
    auth.logout.and.returnValue(of({}));
    create();
    expect(localStorage.getItem('tenantId')).toBeNull();
    expect(router.navigate).toHaveBeenCalledWith(['/login']);
    expect(notifications.error).not.toHaveBeenCalled();
  });

  it('still goes to /login but warns when the server could not end the session', () => {
    auth.logout.and.returnValue(throwError(() => new HttpErrorResponse({ status: 500 })));
    create();
    expect(localStorage.getItem('tenantId')).toBeNull();
    expect(router.navigate).toHaveBeenCalledWith(['/login']);
    expect(notifications.error).toHaveBeenCalledTimes(1);
  });

  it('does not warn when the session was already gone (401)', () => {
    auth.logout.and.returnValue(throwError(() => new HttpErrorResponse({ status: 401 })));
    create();
    expect(router.navigate).toHaveBeenCalledWith(['/login']);
    expect(notifications.error).not.toHaveBeenCalled();
  });
});
