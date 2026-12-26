import { Component, OnInit } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { HttpClient, HttpContext } from '@angular/common/http';
import {environment} from "../../../environments/environment";
import {FormsModule} from "@angular/forms";
import {CommonModule} from "@angular/common";
import {isHandledByCaller, SKIP_ERROR_TOAST, userMessage} from "../../services/http-error";
import Swal from "sweetalert2";

@Component({
  standalone: true,
  selector: 'app-register-invite',
  templateUrl: './register-invite.component.html',
  styleUrls: ['./register-invite.component.scss'],
  imports: [FormsModule, CommonModule]
})
export class RegisterInviteComponent implements OnInit {
  token = '';
  valid = false;
  checked = false;
  verificationFailed = false;
  user = { password: '' };
  private api = `${environment.apiUrl}/api`;

  constructor(private route: ActivatedRoute, private http: HttpClient) {}

  ngOnInit() {
    this.token = this.route.snapshot.queryParamMap.get('token') || '';
    this.http.get<boolean>(`${this.api}/invitations/validate?token=${this.token}`, {
      context: new HttpContext().set(SKIP_ERROR_TOAST, true)
    }).subscribe({
      next: res => {
        this.valid = res;
        this.checked = true;
      },
      error: err => {
        if (err.status === 400 || err.status === 404) {
          // A malformed token is rejected with 400; show the same message as for an unknown token.
          this.valid = false;
          this.checked = true;
        } else {
          // Network or server problem: do not claim the link is bad.
          this.verificationFailed = true;
        }
      }
    });
  }

  submit() {
    this.http.post(`${this.api}/invitations/register?token=` + this.token, this.user, {responseType: 'text'})
    .subscribe({
      next: () => Swal.fire({text: 'Success!', icon: 'success'}),
      error: err => {
        if (isHandledByCaller(err)) {
          Swal.fire({text: userMessage(err, 'Error'), icon: 'error'});
        }
      }
    });
  }
}
