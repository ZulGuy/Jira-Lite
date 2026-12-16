import {ChangeDetectionStrategy, Component, EventEmitter, inject, Input, Output} from '@angular/core';
import { NotificationService } from '../../services/notification.service';
import {ProjectUserService} from "../../services/project-user.service";
import {UserDTO} from "../../types/api.types";
import {ProjectRole} from "../../types/api.types";
import {UserService} from "../../services/user.service";
import {CommonModule} from "@angular/common";
import {FormsModule} from "@angular/forms";

@Component({
  standalone: true,
  selector: 'app-add-user-modal',
  templateUrl: './add-user-modal.component.html',
  styleUrls: ['./add-user-modal.component.scss'],
  imports: [CommonModule, FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class AddUserModalComponent {
  @Input() projectId!: number;
  @Output() close = new EventEmitter<void>();
  @Output() userAddedToProject = new EventEmitter<void>();

  allUsers: UserDTO[] = [];
  filteredUsers: UserDTO[] = [];
  selectedUserId: number;
  selectedRole: ProjectRole;
  searchTerm = '';

  availableRoles: ProjectRole[] = ['ADMIN', 'EDITOR', 'VIEWER'];

  private notifications = inject(NotificationService);

  constructor(private userService: UserService, private projectUserService: ProjectUserService) {
    this.loadUsers();
  }

  loadUsers() {
    this.userService.getAll().subscribe(users => {
      this.allUsers = users;
      this.filteredUsers = users;
    });
  }

  filterUsers(): void {
    const term = this.searchTerm.trim().toLowerCase();
    if (!term) {
      this.filteredUsers = [...this.allUsers];
    } else {
      this.filteredUsers = this.allUsers.filter(user =>
        user.name.toLowerCase().includes(term) ||
        user.email.toLowerCase().includes(term)
      );
    }
  }

  addUser(): void {
    console.log('selectedUserId:', this.selectedUserId);
    console.log('selectedRole:', this.selectedRole);

    if (this.selectedUserId && this.selectedRole) {
      const roles = this.selectedRole ? [this.selectedRole] : [];
      console.log('addUserToProject call:', { userId: this.selectedUserId, roles });
      this.projectUserService.addUserToProject(this.projectId, this.selectedUserId, roles)
      .subscribe({
        next: () => {
          this.userAddedToProject.emit();
          this.closeModal();
        },
        error: err => this.notifications.callerError(err)
      });
    }
  }

  closeModal() {
    this.close.emit();
  }
}
