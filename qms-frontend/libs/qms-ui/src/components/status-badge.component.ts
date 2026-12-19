import { Component, input } from '@angular/core';

@Component({
  selector: 'qms-status-badge',
  standalone: true,
  template: `
    <span
      class="qms-badge"
      [class.sla-breach]="severity() === 'danger'"
      [class.warn]="severity() === 'warn'"
      [class.ok]="severity() === 'ok'"
    >
      {{ label() }}
    </span>
  `,
  styles: `
    .qms-badge {
      display: inline-block;
      padding: 0.25rem 0.65rem;
      border-radius: 999px;
      font-size: 0.85rem;
      font-weight: 700;
      background: #e2e8f0;
      color: #0f172a;
    }
    .qms-badge.ok {
      background: #dcfce7;
      color: #14532d;
    }
    .qms-badge.warn {
      background: #fef3c7;
      color: #78350f;
      border: 1px solid #d97706;
    }
    .qms-badge.sla-breach {
      background: #fee2e2;
      color: #991b1b;
      border: 1px solid #dc2626;
    }
  `,
})
export class StatusBadgeComponent {
  readonly label = input.required<string>();
  readonly severity = input<'neutral' | 'ok' | 'warn' | 'danger'>('neutral');
}
