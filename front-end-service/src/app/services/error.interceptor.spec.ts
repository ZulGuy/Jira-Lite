import { TestBed } from '@angular/core/testing';
import { HttpClient, HttpContext, HttpErrorResponse, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router } from '@angular/router';
import { errorInterceptor } from './error.interceptor';
import { credentialsInterceptor } from './credentials.interceptor';
import { errorMessage, SKIP_ERROR_TOAST, userMessage } from './http-error';
import { NotificationService } from './notification.service';

describe('errorInterceptor', () => {
  let http: HttpClient;
  let httpMock: HttpTestingController;
  let notifications: jasmine.SpyObj<NotificationService>;
  let router: { url: string; navigate: jasmine.Spy };

  beforeEach(() => {
    notifications = jasmine.createSpyObj('NotificationService', ['error']);
    router = { url: '/home', navigate: jasmine.createSpy('navigate') };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([credentialsInterceptor, errorInterceptor])),
        provideHttpClientTesting(),
        { provide: NotificationService, useValue: notifications },
        { provide: Router, useValue: router }
      ]
    });
    http = TestBed.inject(HttpClient);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  function failWith(status: number, body: unknown = null, method: 'GET' | 'POST' = 'GET'): HttpErrorResponse | undefined {
    let received: HttpErrorResponse | undefined;
    const call = method === 'GET' ? http.get('/api/x') : http.post('/api/x', {});
    call.subscribe({ error: e => (received = e) });
    httpMock.expectOne('/api/x').flush(body, { status, statusText: 'err' });
    return received;
  }

  it('shows a toast for 401, 403, 404 and 5xx and rethrows the error', () => {
    [401, 403, 404, 500, 503].forEach(status => {
      notifications.error.calls.reset();
      const received = failWith(status);
      expect(received?.status).toBe(status);
      expect(notifications.error).toHaveBeenCalledTimes(1);
    });
  });

  it('shows a toast when the server is unreachable', () => {
    let received: HttpErrorResponse | undefined;
    http.get('/api/x').subscribe({ error: e => (received = e) });
    httpMock.expectOne('/api/x').error(new ProgressEvent('error'));
    expect(received?.status).toBe(0);
    expect(notifications.error).toHaveBeenCalledWith('No connection to the server');
  });

  it('leaves 400, 409 and 422 of data-changing requests to the caller but still rethrows them', () => {
    [400, 409, 422].forEach(status => {
      const received = failWith(status, 'nope', 'POST');
      expect(received?.status).toBe(status);
    });
    expect(notifications.error).not.toHaveBeenCalled();
  });

  it('shows a toast for 400, 409 and 422 of GET requests, which have no form to report them', () => {
    [400, 409, 422].forEach(status => {
      notifications.error.calls.reset();
      failWith(status, { message: 'Bad id' });
      expect(notifications.error).toHaveBeenCalledOnceWith('Bad id');
    });
  });

  it('stays silent for requests marked with SKIP_ERROR_TOAST but still rethrows', () => {
    let received: HttpErrorResponse | undefined;
    http.get('/api/x', { context: new HttpContext().set(SKIP_ERROR_TOAST, true) })
      .subscribe({ error: e => (received = e) });
    httpMock.expectOne('/api/x').flush(null, { status: 500, statusText: 'err' });
    expect(received?.status).toBe(500);
    expect(notifications.error).not.toHaveBeenCalled();
  });

  it('works together with credentialsInterceptor in the order used by the app', () => {
    http.get('/api/x').subscribe({ error: () => undefined });
    const req = httpMock.expectOne('/api/x');
    expect(req.request.withCredentials).toBeTrue();
    req.flush(null, { status: 500, statusText: 'err' });
    expect(notifications.error).toHaveBeenCalledTimes(1);
  });

  it('redirects to /login on 401 from an application page', () => {
    failWith(401);
    expect(router.navigate).toHaveBeenCalledOnceWith(['/login']);
  });

  it('does not redirect on 401 when already on a public page', () => {
    router.url = '/login';
    failWith(401);
    expect(router.navigate).not.toHaveBeenCalled();
  });

  it('does not redirect for other statuses or for requests that opt out', () => {
    failWith(403);
    failWith(500);
    http.get('/api/x', { context: new HttpContext().set(SKIP_ERROR_TOAST, true) }).subscribe({ error: () => undefined });
    httpMock.expectOne('/api/x').flush(null, { status: 401, statusText: 'Unauthorized' });
    expect(router.navigate).not.toHaveBeenCalled();
  });

  it('does not show anything for successful responses', () => {
    http.get('/api/x').subscribe();
    httpMock.expectOne('/api/x').flush({});
    expect(notifications.error).not.toHaveBeenCalled();
  });
});

describe('errorMessage', () => {
  const err = (status: number, error: unknown = null) =>
    new HttpErrorResponse({ status, error });

  it('maps well-known statuses to fixed messages', () => {
    expect(errorMessage(err(401))).toBe('Your session has ended. Please sign in again');
    expect(errorMessage(err(403))).toBe('You do not have permission to do this');
    expect(errorMessage(err(404))).toBe('Resource not found');
    expect(errorMessage(err(500))).toBe('Server error. Please try again later');
  });

  it('uses the backend message for other statuses', () => {
    expect(errorMessage(err(418, { message: 'teapot' }))).toBe('teapot');
    expect(errorMessage(err(418, 'plain text'))).toBe('plain text');
  });

  it('falls back to a generic message when the body has nothing usable', () => {
    expect(errorMessage(err(418))).toBe('Something went wrong');
  });
});

describe('userMessage', () => {
  const err = (error: unknown) => new HttpErrorResponse({ status: 400, error });

  it('uses a plain string body', () => {
    expect(userMessage(err('Already exists'), 'fallback')).toBe('Already exists');
  });

  it('uses the message of a JSON body', () => {
    expect(userMessage(err({ message: 'Invalid token' }), 'fallback')).toBe('Invalid token');
  });

  it('falls back instead of printing an array or an object without a message', () => {
    expect(userMessage(err([{ methodName: 'x' }]), 'fallback')).toBe('fallback');
    expect(userMessage(err({ detail: 1 }), 'fallback')).toBe('fallback');
    expect(userMessage(err(null), 'fallback')).toBe('fallback');
    expect(userMessage(err(''), 'fallback')).toBe('fallback');
  });
});
