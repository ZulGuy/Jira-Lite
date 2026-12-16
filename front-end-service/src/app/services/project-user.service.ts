import { Injectable } from '@angular/core';
import { HttpClient, HttpContext } from '@angular/common/http';
import { SKIP_ERROR_TOAST } from './http-error';
import { environment } from '../../environments/environment';
import { Observable } from 'rxjs';
import { ProjectUserDTO, ProjectRole } from '../types/api.types';

@Injectable({ providedIn: 'root' })
export class ProjectUserService {
  private api = `${environment.apiUrl}/api/projects`;

  constructor(private http: HttpClient) {}

  getProjectUsers(projectId: number, silent = false): Observable<ProjectUserDTO[]> {
    return this.http.get<ProjectUserDTO[]>(
      `${this.api}/${projectId}/users`,
      silent ? { context: new HttpContext().set(SKIP_ERROR_TOAST, true) } : {}
    );
  }

  addUserToProject(projectId: number, userId: number, roles: ProjectRole[]): Observable<void> {
    return this.http.post<void>(
      `${this.api}/${projectId}/users`,
      { userId, roles }
    );
  }


  updateRoles(projectId: number, userId: number, roles: ProjectRole[]): Observable<void> {
    return this.http.put<void>(
      `${this.api}/${projectId}/users/${userId}/roles`,
      { roles }
    );
  }

  removeUserFromProject(projectId: number, userId: number): Observable<void> {
    return this.http.delete<void>(
      `${this.api}/${projectId}/users/${userId}`
    );
  }

}
