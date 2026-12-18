import { provideHttpClient } from '@angular/common/http';
import { provideZonelessChangeDetection } from '@angular/core';
import { bootstrapApplication } from '@angular/platform-browser';
import { VisitorAppComponent } from './app/app.component';

bootstrapApplication(VisitorAppComponent, {
  providers: [provideZonelessChangeDetection(), provideHttpClient()],
}).catch((err) => console.error(err));
