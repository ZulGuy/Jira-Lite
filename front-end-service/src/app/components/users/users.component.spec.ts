import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { UsersComponent } from './users.component';

describe('UsersComponent', () => {
  let component: UsersComponent;
  let fixture: ComponentFixture<UsersComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ UsersComponent ],
      providers: [ provideHttpClient(), provideHttpClientTesting(), provideRouter([]) ]
    })
    .compileComponents();
  });

  beforeEach(() => {
    fixture = TestBed.createComponent(UsersComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('reads the plain text answer when an invitation is sent again', () => {
    component.resendInvitation('a@a.io');

    const request = TestBed.inject(HttpTestingController)
      .expectOne(r => r.url.includes('/invitations/send'));
    expect(request.request.responseType).toBe('text');
  });

  it('keeps a plus sign in the address when an invitation is sent again', () => {
    component.resendInvitation('a+b@a.io');

    const request = TestBed.inject(HttpTestingController)
      .expectOne(r => r.url.includes('/invitations/send'));
    expect(request.request.urlWithParams).toContain('email=a%2Bb%40a.io');
  });
});
