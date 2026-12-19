import { HttpInterceptorFn } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';

export interface OidcPkceConfig {
  readonly issuerUrl: string;
  readonly clientId: string;
  readonly redirectUri: string;
  readonly scope: string;
}

/**
 * Generates an RFC 7636 PKCE code_verifier & S256 code_challenge for Keycloak OIDC login (DEC-11).
 */
export async function generatePkcePair(): Promise<{
  readonly codeVerifier: string;
  readonly codeChallenge: string;
}> {
  const randomBytes = new Uint8Array(32);
  crypto.getRandomValues(randomBytes);
  const codeVerifier = toBase64Url(randomBytes);
  const digest = await crypto.subtle.digest(
    'SHA-256',
    new TextEncoder().encode(codeVerifier)
  );
  return {
    codeVerifier,
    codeChallenge: toBase64Url(new Uint8Array(digest)),
  };
}

function randomUrlToken(size = 16): string {
  const bytes = new Uint8Array(size);
  crypto.getRandomValues(bytes);
  return toBase64Url(bytes);
}

function toBase64Url(bytes: Uint8Array): string {
  let bin = '';
  for (let i = 0; i < bytes.length; i++) {
    bin += String.fromCharCode(bytes[i]);
  }
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

export function extractJwtRoles(accessToken: string): readonly string[] {
  try {
    const parts = accessToken.split('.');
    if (parts.length < 2) {
      return [];
    }
    const padded = parts[1].replace(/-/g, '+').replace(/_/g, '/');
    const payload = JSON.parse(atob(padded)) as { realm_access?: { roles?: string[] } };
    return Array.isArray(payload.realm_access?.roles) ? payload.realm_access.roles : [];
  } catch {
    return [];
  }
}

@Injectable({ providedIn: 'root' })
export class QmsAuthPkceService {
  readonly accessToken = signal<string | null>(null);
  readonly refreshToken = signal<string | null>(null);
  readonly idToken = signal<string | null>(null);
  readonly actorRoles = signal<readonly string[]>([]);

  async buildAuthorizeUrl(config: OidcPkceConfig): Promise<string> {
    const { codeVerifier, codeChallenge } = await generatePkcePair();
    const state = randomUrlToken(16);
    const nonce = randomUrlToken(16);
    if (typeof sessionStorage !== 'undefined') {
      sessionStorage.setItem('oneqms_pkce_verifier', codeVerifier);
      sessionStorage.setItem('oneqms_oidc_state', state);
      sessionStorage.setItem('oneqms_oidc_nonce', nonce);
    }
    const params = new URLSearchParams({
      response_type: 'code',
      client_id: config.clientId,
      redirect_uri: config.redirectUri,
      scope: config.scope,
      state,
      nonce,
      code_challenge: codeChallenge,
      code_challenge_method: 'S256',
    });
    return `${config.issuerUrl}/protocol/openid-connect/auth?${params.toString()}`;
  }

  async exchangeAuthorizationCode(
    config: OidcPkceConfig,
    code: string,
    returnedState: string | null
  ): Promise<boolean> {
    if (typeof sessionStorage === 'undefined') {
      return false;
    }
    const expectedState = sessionStorage.getItem('oneqms_oidc_state');
    const codeVerifier = sessionStorage.getItem('oneqms_pkce_verifier');
    if (!codeVerifier || !expectedState || expectedState !== returnedState) {
      return false;
    }

    const body = new URLSearchParams({
      grant_type: 'authorization_code',
      client_id: config.clientId,
      redirect_uri: config.redirectUri,
      code,
      code_verifier: codeVerifier,
    });
    const resp = await fetch(`${config.issuerUrl}/protocol/openid-connect/token`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: body.toString(),
    });
    if (!resp.ok) {
      return false;
    }
    const tokens = (await resp.json()) as {
      access_token: string;
      refresh_token?: string;
      id_token?: string;
    };
    this.setSession(tokens.access_token, extractJwtRoles(tokens.access_token));
    this.refreshToken.set(tokens.refresh_token ?? null);
    this.idToken.set(tokens.id_token ?? null);
    sessionStorage.removeItem('oneqms_pkce_verifier');
    sessionStorage.removeItem('oneqms_oidc_state');
    return true;
  }

  async refreshAccessToken(config: OidcPkceConfig): Promise<boolean> {
    const rt = this.refreshToken();
    if (!rt) {
      return false;
    }
    const body = new URLSearchParams({
      grant_type: 'refresh_token',
      client_id: config.clientId,
      refresh_token: rt,
    });
    const resp = await fetch(`${config.issuerUrl}/protocol/openid-connect/token`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: body.toString(),
    });
    if (!resp.ok) {
      this.logout();
      return false;
    }
    const tokens = (await resp.json()) as { access_token: string; refresh_token?: string };
    this.setSession(tokens.access_token, extractJwtRoles(tokens.access_token));
    if (tokens.refresh_token) {
      this.refreshToken.set(tokens.refresh_token);
    }
    return true;
  }

  buildLogoutUrl(config: OidcPkceConfig, postLogoutRedirectUri: string): string {
    const params = new URLSearchParams({
      client_id: config.clientId,
      post_logout_redirect_uri: postLogoutRedirectUri,
    });
    const idTok = this.idToken();
    if (idTok) {
      params.set('id_token_hint', idTok);
    }
    return `${config.issuerUrl}/protocol/openid-connect/logout?${params.toString()}`;
  }

  hasAnyRole(required: readonly string[]): boolean {
    const current = this.actorRoles();
    if (current.length === 0) {
      return false;
    }
    return required.some((r) => current.includes(r));
  }

  setSession(token: string, roles: readonly string[]): void {
    this.accessToken.set(token);
    this.actorRoles.set(roles);
  }

  logout(): void {
    this.accessToken.set(null);
    this.refreshToken.set(null);
    this.idToken.set(null);
    this.actorRoles.set([]);
  }
}

/**
 * Functional HTTP interceptor attaching OAuth 2.0 Bearer JWT to /api/v1 requests (relative or absolute).
 */
export const qmsBearerAuthInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(QmsAuthPkceService);
  const token = auth.accessToken();
  if (!token || !req.url.includes('/api/v1')) {
    return next(req);
  }
  return next(
    req.clone({
      setHeaders: { Authorization: `Bearer ${token}` },
    })
  );
};
