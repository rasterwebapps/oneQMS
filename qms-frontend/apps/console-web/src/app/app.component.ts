import { Component, computed, inject, signal } from '@angular/core';
import { QmsAuthPkceService } from '@oneqms/api-client';
import { AdminSetupComponent } from './admin/admin-setup.component';
import { TduLayoutStudioComponent } from './admin/tdu-layout-studio.component';
import { DoctorRoomComponent } from './doctor/doctor-room.component';
import { CentralHqComponent } from './hq/central-hq.component';
import { ManagerFloorViewComponent } from './manager/manager-floor-view.component';
import { MisDashboardComponent } from './mis/mis-dashboard.component';
import { OperatorConsoleComponent } from './operator/operator-console.component';

type ConsoleTab = 'operator' | 'quick' | 'manager' | 'studio' | 'admin' | 'hq' | 'mis';

@Component({
  selector: 'qms-console-root',
  standalone: true,
  imports: [
    OperatorConsoleComponent,
    DoctorRoomComponent,
    ManagerFloorViewComponent,
    TduLayoutStudioComponent,
    AdminSetupComponent,
    CentralHqComponent,
    MisDashboardComponent,
  ],
  template: `
    <div class="console-shell">
      <header class="top-bar">
        <h1>{{ title() }}</h1>
        <nav aria-label="Console Workspace Navigation" class="tab-nav">
          <button type="button" class="tab-btn" [class.active]="activeTab() === 'operator'" (click)="activeTab.set('operator')">Operator</button>
          <button type="button" class="tab-btn" [class.active]="activeTab() === 'quick'" (click)="activeTab.set('quick')">1-Tap Desk</button>
          @if (canManageFloor()) {
            <button type="button" class="tab-btn" [class.active]="activeTab() === 'manager'" (click)="activeTab.set('manager')">Floor &amp; Chat</button>
            <button type="button" class="tab-btn" [class.active]="activeTab() === 'studio'" (click)="activeTab.set('studio')">TDU &amp; Signage</button>
            <button type="button" class="tab-btn" [class.active]="activeTab() === 'admin'" (click)="activeTab.set('admin')">Admin &amp; Security</button>
          }
          @if (canAccessHq()) {
            <button type="button" class="tab-btn" [class.active]="activeTab() === 'hq'" (click)="activeTab.set('hq')">Central HQ</button>
          }
          @if (canViewMis()) {
            <button type="button" class="tab-btn" [class.active]="activeTab() === 'mis'" (click)="activeTab.set('mis')">MIS &amp; SLA</button>
          }
          @if (auth.accessToken()) {
            <button type="button" class="tab-btn auth-btn" (click)="signOut()">Sign Out</button>
          } @else {
            <button type="button" class="tab-btn auth-btn" (click)="signIn()">OIDC Sign In</button>
          }
        </nav>
      </header>

      <main aria-label="oneQMS Console Content" class="workspace-main">
        @switch (activeTab()) {
          @case ('operator') { <qms-operator-console /> }
          @case ('quick') { <qms-doctor-room /> }
          @case ('manager') { <qms-manager-floor-view /> }
          @case ('studio') { <qms-tdu-layout-studio /> }
          @case ('admin') { <qms-admin-setup /> }
          @case ('hq') { <qms-central-hq /> }
          @case ('mis') { <qms-mis-dashboard /> }
        }
      </main>
    </div>
  `,
  styles: `
    .console-shell { min-height: 100vh; background: #f1f5f9; color: #0f172a; }
    .top-bar {
      background: #0f172a;
      color: #ffffff;
      padding: 1rem 1.5rem;
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      gap: 1rem;
    }
    .top-bar h1 { margin: 0; font-size: 1.35rem; }
    .tab-nav { display: flex; gap: 0.5rem; flex-wrap: wrap; }
    .tab-btn {
      min-height: 44px;
      padding: 0.45rem 0.9rem;
      border-radius: 8px;
      border: 1px solid #475569;
      background: transparent;
      color: #e2e8f0;
      font-weight: 700;
      cursor: pointer;
    }
    .tab-btn.active { background: #ffffff; color: #0f172a; }
    .auth-btn { border-color: #38bdf8; color: #38bdf8; }
    .workspace-main { max-width: 1240px; margin: 0 auto; padding: 1.5rem; }
  `,
})
export class ConsoleAppComponent {
  readonly auth = inject(QmsAuthPkceService);
  readonly title = signal('oneQMS Operations, Manager & HQ Console');
  readonly activeTab = signal<ConsoleTab>('operator');

  constructor() {
    void this.handleOidcCallbackIfPresent();
  }

  private async handleOidcCallbackIfPresent(): Promise<void> {
    if (typeof window === 'undefined') {
      return;
    }
    const params = new URLSearchParams(window.location.search);
    const code = params.get('code');
    const state = params.get('state');
    if (code) {
      await this.auth.exchangeAuthorizationCode(this.oidcConfig(), code, state);
      const cleanUrl = `${window.location.pathname}${window.location.hash}`;
      window.history.replaceState({}, document.title, cleanUrl);
    }
  }

  /**
   * RBAC tab visibility (FR-CFG-006): when authenticated, only TENANT_ADMIN / SITE_MANAGER
   * see TDU Studio & Floor Manager tabs; unauthenticated local preview keeps operator view default.
   */
  readonly canManageFloor = computed(() => {
    const roles = this.auth.actorRoles();
    return roles.length === 0 || this.auth.hasAnyRole(['PLATFORM_ADMIN', 'TENANT_ADMIN', 'SITE_MANAGER']);
  });

  readonly canAccessHq = computed(() => {
    const roles = this.auth.actorRoles();
    return roles.length === 0 || this.auth.hasAnyRole(['PLATFORM_ADMIN', 'TENANT_ADMIN']);
  });

  readonly canViewMis = computed(() => {
    const roles = this.auth.actorRoles();
    return roles.length === 0 || this.auth.hasAnyRole(['PLATFORM_ADMIN', 'TENANT_ADMIN', 'SITE_MANAGER', 'ANALYST', 'AUDITOR']);
  });

  private oidcConfig() {
    const origin = typeof window !== 'undefined' ? window.location.origin : 'http://localhost:8080';
    return {
      issuerUrl: `${origin}/auth/realms/oneqms`,
      clientId: 'oneqms-console-web',
      redirectUri: `${origin}/console/`,
      scope: 'openid profile email token:issue token:read queue:operate display:subscribe report:read',
    };
  }

  async signIn(): Promise<void> {
    const url = await this.auth.buildAuthorizeUrl(this.oidcConfig());
    if (typeof window !== 'undefined') {
      window.location.assign(url);
    }
  }

  signOut(): void {
    const logoutUrl = this.auth.buildLogoutUrl(this.oidcConfig(), this.oidcConfig().redirectUri);
    this.auth.logout();
    if (typeof window !== 'undefined') {
      window.location.assign(logoutUrl);
    }
  }
}
