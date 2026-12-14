import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';

/** корневой компонент, который показывает страницу по текущему маршруту. */
@Component({
  selector: 'app-root',
  standalone: true,
  imports: [RouterOutlet],
  templateUrl: './app.html',
  styleUrl: './app.scss'
})
export class App {
}