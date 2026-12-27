import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { TaskDetailComponent } from './task-detail.component';
import { TaskDTO, UserDTO } from '../../types/api.types';

describe('TaskDetailComponent', () => {
  let component: TaskDetailComponent;
  let fixture: ComponentFixture<TaskDetailComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ TaskDetailComponent ],
      providers: [ provideHttpClient(), provideHttpClientTesting(), provideRouter([]) ]
    })
    .compileComponents();
  });

  beforeEach(() => {
    fixture = TestBed.createComponent(TaskDetailComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should not offer to leave a task without a reporter', () => {
    component.task = { id: 1, projectId: 1, initiatorId: 7 } as TaskDTO;
    component.users = [{ id: 7, name: 'Alice' } as UserDTO];
    fixture.detectChanges();

    const fields: HTMLElement[] = Array.from(
      fixture.nativeElement.querySelectorAll('.sidebar-field'),
    );
    const reporter = fields.find(
      field => field.querySelector('.sidebar-label')?.textContent?.trim() === 'Reporter',
    )!;
    const options = Array.from(reporter.querySelectorAll('option'), o => o.textContent?.trim());

    expect(options).toEqual(['Alice']);
  });
});
