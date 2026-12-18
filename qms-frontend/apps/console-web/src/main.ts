import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { provideZonelessChangeDetection } from '@angular/core';
import { bootstrapApplication } from '@angular/platform-browser';
import { qmsBearerAuthInterceptor } from '@oneqms/api-client';
import { ConsoleAppComponent } from './app/app.component';

bootstrapApplication(ConsoleAppComponent, {
  providers: [
    provideZonelessChangeDetection(),
    provideHttpClient(withInterceptors([qmsBearerAuthInterceptor])),
  ],
}).catch((err) => console.error(err));
