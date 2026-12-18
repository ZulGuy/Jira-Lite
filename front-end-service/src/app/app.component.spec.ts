import { NavigationEnd, Router } from '@angular/router';
import { Subject } from 'rxjs';
import { AppComponent } from './app.component';

describe('AppComponent', () => {
  let events: Subject<NavigationEnd>;
  let app: AppComponent;

  const navigateTo = (url: string) => events.next(new NavigationEnd(1, url, url));

  beforeEach(() => {
    events = new Subject<NavigationEnd>();
    app = new AppComponent({ events } as unknown as Router);
  });

  it('does not show the topbar before the first navigation has finished', () => {
    // The auth guard may still redirect an anonymous visitor to /login. The topbar loads data in
    // ngOnInit, which fails with 403 without a session and used to show an error toast there.
    expect(app.showTopbar).toBeFalse();
  });

  it('shows the topbar on application pages', () => {
    navigateTo('/home');
    expect(app.showTopbar).toBeTrue();
  });

  it('hides the topbar on authentication pages', () => {
    ['/login', '/register', '/forgot-password', '/reset-password?token=t', '/register-invite'].forEach(url => {
      navigateTo(url);
      expect(app.showTopbar).withContext(url).toBeFalse();
    });
  });

  it('shows the topbar again after leaving an authentication page', () => {
    navigateTo('/login');
    navigateTo('/home');
    expect(app.showTopbar).toBeTrue();
  });
});
