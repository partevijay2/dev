import { Component, EventEmitter, Output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Task } from '../../models/task.model';
import { TaskService } from '../../services/task.service';

@Component({
  selector: 'app-task-form',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './task-form.component.html',
  styleUrl: './task-form.component.css'
})
export class TaskFormComponent {
  @Output() taskAdded = new EventEmitter<Task>(); // Notify parent when a task is added
  
  newTaskTitle: string = '';

  constructor(private taskService: TaskService) {}

  onSubmit() {
    if (!this.newTaskTitle.trim()) {
      return; // Do nothing if it's empty
    }

    const newTask: Task = {
      title: this.newTaskTitle,
      completed: false
    };

    this.taskService.createTask(newTask).subscribe({
      next: (createdTask) => {
        // Clear the form
        this.newTaskTitle = '';
        // Emit the event to the parent component
        this.taskAdded.emit(createdTask);
      },
      error: (error) => {
        console.error('Error creating task:', error);
      }
    });
  }
}
