import { Component } from '@angular/core';
import { NavigationEnd, Router, RouterOutlet } from '@angular/router';
import { TopbarComponent } from './components/topbar/topbar.component';
import { CommonModule } from '@angular/common';
import { filter } from 'rxjs/operators';
import { isAuthRoute } from './auth-routes';

@Component({
  standalone: true,
  selector: 'app-root',
  templateUrl: './app.component.html',
  styleUrls: ['./app.component.scss'],
  imports: [RouterOutlet, TopbarComponent, CommonModule]
})
export class AppComponent {
  title = 'kanban-board-fronts-angular';
  // Hidden until the first navigation has finished: the auth guard may still redirect an
  // anonymous visitor to /login, and the topbar's data request would fail with 403 before that.
  showTopbar = false;

  constructor(private router: Router) {
    this.router.events
      .pipe(filter(e => e instanceof NavigationEnd))
      .subscribe((e: NavigationEnd) => {
        this.showTopbar = !isAuthRoute(e.urlAfterRedirects);
      });
  }
}
