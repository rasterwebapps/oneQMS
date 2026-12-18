import { Component, input, output } from '@angular/core';
import {
  LAUNCH_LOCALES,
  LOCALE_DISPLAY_NAMES,
  LaunchLocale,
} from '@oneqms/i18n';

@Component({
  selector: 'qms-language-switcher',
  standalone: true,
  template: `
    <div role="group" aria-label="Language selection" class="qms-lang-bar">
      @for (loc of locales; track loc) {
        <button
          type="button"
          class="qms-lang-btn"
          [class.active]="activeLocale() === loc"
          [attr.aria-pressed]="activeLocale() === loc"
          (click)="localeSelected.emit(loc)"
        >
          {{ labels[loc] }}
        </button>
      }
    </div>
  `,
  styles: `
    .qms-lang-bar {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
    }
    .qms-lang-btn {
      min-height: 48px;
      min-width: 88px;
      padding: 0.5rem 1rem;
      border-radius: 8px;
      border: 2px solid #1e293b;
      background: #ffffff;
      color: #0f172a;
      font-size: 1rem;
      font-weight: 600;
      cursor: pointer;
    }
    .qms-lang-btn.active {
      background: #0f172a;
      color: #ffffff;
    }
    .qms-lang-btn:focus-visible {
      outline: 3px solid #2563eb;
      outline-offset: 2px;
    }
  `,
})
export class LanguageSwitcherComponent {
  readonly activeLocale = input<LaunchLocale>('en');
  readonly localeSelected = output<LaunchLocale>();

  readonly locales = LAUNCH_LOCALES;
  readonly labels = LOCALE_DISPLAY_NAMES;
}
