import { Component, inject, OnInit } from "@angular/core";
import { NotificationService } from "../../services/notification.service";
import { Router } from "@angular/router";
import { ProjectService } from '../../services/project.service';
import { RecentProjectService } from '../../services/recent-project.service';
import { ProjectDTO } from "../../types/api.types";
import {CommonModule} from "@angular/common";
import {CreateProjectModalComponent} from "../../components/create-project-modal/create-project-modal.component";

@Component({
  standalone: true,
  selector: 'app-projects-list',
  templateUrl: './projects-list.component.html',
  styleUrls: ['./projects-list.component.scss'],
  imports: [CommonModule, CreateProjectModalComponent]
})
export class ProjectsListComponent implements OnInit {
  projects: ProjectDTO[] = [];
  showCreateProjectModal = false;

  private notifications = inject(NotificationService);

  constructor(
    private projectService: ProjectService,
    private recentProjectService: RecentProjectService,
    private router: Router
  ) {}

  ngOnInit() {
    this.projectService.getAll().subscribe(data => this.projects = data);
  }

  openProject(project: ProjectDTO) {
    this.recentProjectService.setRecentProject({
      id: String(project.id),
      name: project.name,
      description: project.description
    });

    this.router.navigate(['/projects', project.id]);
  }

  createProject() {
    const name = prompt('Project name?');
    const description = prompt('Project description?');

    if (name) {
      this.projectService.createProject({ name, description: description || '' })
      .subscribe({
        next: () => this.projectService.getAll().subscribe(data => this.projects = data),
        error: err => this.notifications.callerError(err)
      });
    }
  }

  deleteProject(project: ProjectDTO, event: MouseEvent) {
    event.stopPropagation();

    if (confirm(`Are you sure you want to delete the project "${project.name}"?`)) {
      this.projectService.deleteProject(project.id).subscribe({
        next: () => this.projects = this.projects.filter(p => p.id !== project.id),
        error: err => this.notifications.callerError(err)
      });
    }
  }

  handleProjectCreated(event: { name: string, description: string }) {
    this.projectService.createProject({ name: event.name, description: event.description })
    .subscribe({
      next: () => this.projectService.getAll().subscribe(data => this.projects = data),
      error: err => this.notifications.callerError(err)
    });
  }


}
