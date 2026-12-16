import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { RegisterInviteComponent } from './register-invite.component';

describe('RegisterInviteComponent', () => {
  let component: RegisterInviteComponent;
  let fixture: ComponentFixture<RegisterInviteComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ RegisterInviteComponent ],
      providers: [ provideHttpClient(), provideHttpClientTesting(), provideRouter([]) ]
    })
    .compileComponents();
  });

  beforeEach(() => {
    fixture = TestBed.createComponent(RegisterInviteComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });
});
