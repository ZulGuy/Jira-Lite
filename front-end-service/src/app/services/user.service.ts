import {Injectable} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {environment} from '../../environments/environment';
import {Observable} from 'rxjs';
import {UserDTO} from '../types/api.types';

@Injectable({providedIn: 'root'})
export class UserService {
  private api = `${environment.apiUrl}/api/users`;

  constructor(private http: HttpClient) {
  }

  getAll(query = ''): Observable<UserDTO[]> {
    return this.http.get<UserDTO[]>(`${this.api}?query=${query}`);
  }

  // get current user
  getCurrentUser(): Observable<UserDTO> {
    return this.http.get<UserDTO>(`${this.api}/current`);
  }

  // get user by id
  getUserById(id: number): Observable<UserDTO> {
    return this.http.get<UserDTO>(`${this.api}/${id}`);
  }

  // toggle active status
  toggleActive(id: number): Observable<UserDTO> {
    return this.http.patch<UserDTO>(`${this.api}/${id}/toggle-active`, {});
  }

  createUser(user: UserDTO): Observable<UserDTO> {
    return this.http.post<UserDTO>(this.api, user);
  }

  deleteUser(id: number): Observable<string> {
    return this.http.delete<string>(`${this.api}/${id}`, {
      responseType: 'text' as 'json'
    });
  }

  updateUser(user: UserDTO): Observable<UserDTO> {
    return this.http.put<UserDTO>(`${this.api}/${user.id}`, user);
  }
}
