import { ApplicationConfig } from '@angular/core';
import { provideRouter } from '@angular/router';
import { HTTP_INTERCEPTORS, provideHttpClient, withInterceptors, withInterceptorsFromDi } from '@angular/common/http';
import { routes } from './app.routes';
import { TenantInterceptor } from './services/tenant.interceptor';
import { credentialsInterceptor } from './services/credentials.interceptor';

export const appConfig: ApplicationConfig = {
  providers: [
    provideRouter(routes),
    provideHttpClient(withInterceptorsFromDi(), withInterceptors([credentialsInterceptor])),
    { provide: HTTP_INTERCEPTORS, useClass: TenantInterceptor, multi: true }
  ]
};
