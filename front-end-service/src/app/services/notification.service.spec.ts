import { TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import Swal from 'sweetalert2';
import { NotificationService } from './notification.service';

describe('NotificationService', () => {
  let service: NotificationService;
  let fire: jasmine.Spy;

  beforeEach(() => {
    fire = spyOn(Swal, 'fire').and.resolveTo({} as any);
    service = TestBed.inject(NotificationService);
  });

  it('shows an error toast with the given message', () => {
    service.error('boom');
    expect(fire).toHaveBeenCalledTimes(1);
    expect(fire.calls.mostRecent().args[0]).toEqual(jasmine.objectContaining({ toast: true, icon: 'error', title: 'boom' }));
  });

  it('shows identical messages only once within the duplicate window', () => {
    service.error('boom');
    service.error('boom');
    service.error('boom');
    expect(fire).toHaveBeenCalledTimes(1);
  });

  it('shows different messages separately', () => {
    service.error('one');
    service.error('two');
    expect(fire).toHaveBeenCalledTimes(2);
  });

  it('shows the same message again after the duplicate window', () => {
    const now = spyOn(Date, 'now');
    now.and.returnValue(1000);
    service.error('boom');
    now.and.returnValue(6000);
    service.error('boom');
    expect(fire).toHaveBeenCalledTimes(2);
  });

  describe('callerError', () => {
    it('shows a toast for statuses the interceptor leaves to the caller', () => {
      service.callerError(new HttpErrorResponse({ status: 409, error: 'Already exists' }));
      expect(fire.calls.mostRecent().args[0]).toEqual(jasmine.objectContaining({ title: 'Already exists' }));
    });

    it('stays silent for statuses the interceptor has already reported', () => {
      service.callerError(new HttpErrorResponse({ status: 500 }));
      expect(fire).not.toHaveBeenCalled();
    });
  });
});
