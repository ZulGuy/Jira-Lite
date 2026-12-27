import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { throwError } from 'rxjs';
import Swal from 'sweetalert2';
import { LoginComponent } from './login.component';
import { AuthService } from '../../services/auth.service';
import { NotificationService } from '../../services/notification.service';

describe('LoginComponent', () => {
  let component: LoginComponent;
  let fixture: ComponentFixture<LoginComponent>;
  let auth: jasmine.SpyObj<AuthService>;
  let notifications: jasmine.SpyObj<NotificationService>;
  let swal: jasmine.Spy;

  beforeEach(async () => {
    auth = jasmine.createSpyObj('AuthService', ['login']);
    notifications = jasmine.createSpyObj('NotificationService', ['error']);
    swal = spyOn(Swal, 'fire').and.resolveTo({} as any);
    await TestBed.configureTestingModule({
      imports: [LoginComponent],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: auth },
        { provide: NotificationService, useValue: notifications }
      ]
    }).compileComponents();

    fixture = TestBed.createComponent(LoginComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  [400, 401, 403].forEach(status => {
    it(`reports wrong credentials once on ${status} and does not use the error toast`, () => {
      auth.login.and.returnValue(throwError(() => new HttpErrorResponse({ status })));
      component.login();
      expect(component.loginFailed).toBeTrue();
      expect(swal).toHaveBeenCalledTimes(1);
      expect(notifications.error).not.toHaveBeenCalled();
    });
  });

  [0, 500].forEach(status => {
    it(`shows the server problem and not a credentials message on ${status}`, () => {
      auth.login.and.returnValue(throwError(() => new HttpErrorResponse({ status })));
      component.login();
      expect(component.loginFailed).toBeFalse();
      expect(swal).not.toHaveBeenCalled();
      expect(notifications.error).toHaveBeenCalledTimes(1);
    });
  });

  it('tells the user which rule the input broke on 400', () => {
    const message = 'password: Password must be at least 8 characters long';
    auth.login.and.returnValue(throwError(() => new HttpErrorResponse({ status: 400, error: { message } })));
    component.login();
    expect(swal).toHaveBeenCalledOnceWith(jasmine.objectContaining({ text: message }));
  });
});
