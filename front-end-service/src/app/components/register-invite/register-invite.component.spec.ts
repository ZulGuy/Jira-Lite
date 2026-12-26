import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { RegisterInviteComponent } from './register-invite.component';
import { NotificationService } from '../../services/notification.service';

describe('RegisterInviteComponent', () => {
  let fixture: ComponentFixture<RegisterInviteComponent>;
  let component: RegisterInviteComponent;
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [RegisterInviteComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: NotificationService, useValue: jasmine.createSpyObj('NotificationService', ['error']) },
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: { get: () => 'tok' } } } }
      ]
    }).compileComponents();

    fixture = TestBed.createComponent(RegisterInviteComponent);
    component = fixture.componentInstance;
    httpMock = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
  });

  afterEach(() => httpMock.verify());

  const validateRequest = () => httpMock.expectOne(r => r.url.includes('/invitations/validate'));

  it('shows the form for a valid invitation', () => {
    validateRequest().flush(true);
    fixture.detectChanges();
    expect(component.valid).toBeTrue();
    expect(fixture.nativeElement.querySelector('.alert-danger')).toBeNull();
  });

  it('shows the invalid-link message for an unknown token', () => {
    validateRequest().flush(false);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.alert-danger')).not.toBeNull();
  });

  it('shows the invalid-link message when the server rejects the token with 400', () => {
    validateRequest().flush({ message: 'Invalid token' }, { status: 400, statusText: 'Bad Request' });
    fixture.detectChanges();
    expect(component.checked).toBeTrue();
    expect(fixture.nativeElement.querySelector('.alert-danger')).not.toBeNull();
  });

  it('reads the plain text answer of a successful registration', () => {
    validateRequest().flush(true);

    component.submit();

    const request = httpMock.expectOne(r => r.url.includes('/invitations/register'));
    expect(request.request.responseType).toBe('text');
  });

  [0, 500].forEach(status => {
    it(`does not call the link invalid when the check fails with ${status}`, () => {
      validateRequest().flush(null, { status, statusText: 'err' });
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('.alert-danger')).toBeNull();
      expect(fixture.nativeElement.querySelector('.alert-warning')).not.toBeNull();
      expect(component.valid).toBeFalse();
    });
  });
});
