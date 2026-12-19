import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import {
  ActiveTokenSummary,
  ApiClientDto,
  DisplayUnitProfile,
  EmergencyBroadcastDto,
  FloorChatMessageDto,
  FloorCounterStatusDto,
  GlobalTokenModeState,
  LanguageChangeRequestDto,
  LicenseStatusDto,
  MisServiceRollup,
  OperatorCallNextRequest,
  ServiceCatalogItem,
  ServicePointSummary,
  SiteSummary,
  TokenIssueRequest,
  TokenIssueResponse,
  WebhookDlqDeliveryDto,
  WsTicketResponse,
} from './models';

export const QMS_API_BASE_PATH = '/api/v1';

/**
 * Strongly typed Angular API client aligned 100% with oneQMS Spring Boot controllers and docs/contracts/openapi.yaml.
 */
@Injectable({ providedIn: 'root' })
export class QmsApiService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = QMS_API_BASE_PATH;

  listSites(): Observable<SiteSummary[]> {
    return this.http.get<SiteSummary[]>(`${this.baseUrl}/sites`);
  }

  listServices(sitePublicId: string): Observable<ServiceCatalogItem[]> {
    return this.http.get<ServiceCatalogItem[]>(
      `${this.baseUrl}/sites/${encodeURIComponent(sitePublicId)}/services`
    );
  }

  listServicePoints(sitePublicId: string): Observable<ServicePointSummary[]> {
    return this.http.get<ServicePointSummary[]>(
      `${this.baseUrl}/sites/${encodeURIComponent(sitePublicId)}/service-points`
    );
  }

  issueToken(req: TokenIssueRequest, idempotencyKey: string): Observable<TokenIssueResponse> {
    const body = {
      serviceIds: req.serviceIds && req.serviceIds.length > 0 ? req.serviceIds : [req.servicePublicId],
      categoryWeight: req.categoryWeight ?? 10,
      preferredLanguage: req.preferredLanguage ?? 'en',
      sourceChannel: req.sourceChannel ?? 'KIOSK',
      ...(req.externalRef ? { externalRef: req.externalRef } : {}),
      ...(req.numberScope ? { numberScope: req.numberScope } : {}),
      ...(req.roaming !== undefined ? { roaming: req.roaming } : {}),
    };
    return this.http
      .post<Record<string, unknown>>(
        `${this.baseUrl}/sites/${encodeURIComponent(req.sitePublicId)}/tokens`,
        body,
        { headers: new HttpHeaders({ 'Idempotency-Key': idempotencyKey }) }
      )
      .pipe(map((raw) => this.normalizeTokenIssueResponse(raw)));
  }

  checkInAppointment(
    sitePublicId: string,
    bookingCode: string,
    idempotencyKey: string
  ): Observable<TokenIssueResponse> {
    return this.http
      .post<Record<string, unknown>>(
        `${this.baseUrl}/sites/${encodeURIComponent(sitePublicId)}/appointments/checkin`,
        { externalRef: bookingCode },
        { headers: new HttpHeaders({ 'Idempotency-Key': idempotencyKey }) }
      )
      .pipe(
        map((raw) => {
          const tokenRaw = (raw['token'] as Record<string, unknown>) ?? raw;
          return this.normalizeTokenIssueResponse(tokenRaw);
        })
      );
  }

  callNext(req: OperatorCallNextRequest, idempotencyKey: string): Observable<ActiveTokenSummary | null> {
    let headers = new HttpHeaders({ 'Idempotency-Key': idempotencyKey });
    if (req.actedBy) {
      headers = headers.set('X-Acted-By-User', req.actedBy);
    }
    const body = {
      completeCurrent: Boolean(req.completeCurrent),
      ...(req.overrideLanguage ? { overrideLanguage: req.overrideLanguage } : {}),
    };
    return this.http
      .post<Record<string, unknown> | null>(
        `${this.baseUrl}/service-points/${encodeURIComponent(req.servicePointPublicId)}/call-next`,
        body,
        { headers }
      )
      .pipe(map((raw) => (raw ? this.normalizeStageSummary(raw) : null)));
  }

  transitionStage(
    stagePublicId: string,
    action: 'recall' | 'serve' | 'start' | 'hold' | 'skip' | 'complete' | 'no-show',
    idempotencyKey: string,
    overrideLanguage?: string
  ): Observable<ActiveTokenSummary> {
    const backendAction = action === 'serve' ? 'start' : action;
    const body = backendAction === 'recall' && overrideLanguage ? { overrideLanguage } : {};
    return this.http
      .post<Record<string, unknown>>(
        `${this.baseUrl}/stages/${encodeURIComponent(stagePublicId)}/${backendAction}`,
        body,
        { headers: new HttpHeaders({ 'Idempotency-Key': idempotencyKey }) }
      )
      .pipe(map((raw) => this.normalizeStageSummary(raw)));
  }

  listPendingLanguageRequests(): Observable<LanguageChangeRequestDto[]> {
    return this.http
      .get<Record<string, unknown>[]>(`${this.baseUrl}/displays/language-requests`)
      .pipe(map((list) => list.map((r) => this.normalizeLanguageRequest(r))));
  }

  requestDisplayLanguageChange(
    displayPublicId: string,
    requestedLanguage: string,
    reason: string
  ): Observable<LanguageChangeRequestDto> {
    return this.http
      .post<Record<string, unknown>>(
        `${this.baseUrl}/displays/${encodeURIComponent(displayPublicId)}/language-requests`,
        { languages: [requestedLanguage], reason }
      )
      .pipe(map((r) => this.normalizeLanguageRequest(r)));
  }

  decideDisplayLanguageRequest(
    requestPublicId: string,
    approved: boolean,
    note = ''
  ): Observable<LanguageChangeRequestDto> {
    const decisionPath = approved ? 'approve' : 'reject';
    return this.http
      .post<Record<string, unknown>>(
        `${this.baseUrl}/displays/language-requests/${encodeURIComponent(requestPublicId)}/${decisionPath}`,
        note ? { note } : {}
      )
      .pipe(map((r) => this.normalizeLanguageRequest(r)));
  }

  updateDisplayLanguages(
    displayPublicId: string,
    languages: readonly string[],
    reason: string
  ): Observable<DisplayUnitProfile> {
    return this.http.patch<DisplayUnitProfile>(
      `${this.baseUrl}/displays/${encodeURIComponent(displayPublicId)}/languages`,
      { languages, reason }
    );
  }

  updateDisplayProfile(
    displayPublicId: string,
    profile: Partial<DisplayUnitProfile>,
    _etag: string
  ): Observable<DisplayUnitProfile> {
    const langs = profile.syncedLanguages ?? (profile.defaultLanguage ? [profile.defaultLanguage] : ['en']);
    return this.updateDisplayLanguages(displayPublicId, langs, 'TDU layout studio update');
  }

  toggleGlobalTokenMode(
    sitePublicId: string,
    enabled: boolean,
    scope: 'SITE' | 'TENANT',
    breakGlassOverride = false,
    reason = 'Site Manager toggle'
  ): Observable<GlobalTokenModeState> {
    return this.http.patch<GlobalTokenModeState>(
      `${this.baseUrl}/sites/${encodeURIComponent(sitePublicId)}/global-token-policy`,
      {
        enabled,
        uniquenessScope: scope,
        tokenPrefix: 'G',
        allowParallelQueues: false,
        allowMixedMode: true,
        executionMode: 'AUTO_SCHEDULE_IF_ACTIVE',
        forceBreakGlass: breakGlassOverride,
        reason,
      }
    );
  }

  publishEmergencyBroadcast(
    sitePublicId: string,
    payload: Omit<EmergencyBroadcastDto, 'issuedAtUtc'>
  ): Observable<EmergencyBroadcastDto> {
    return this.http.post<EmergencyBroadcastDto>(
      `${this.baseUrl}/announcements/broadcast`,
      {
        siteId: sitePublicId,
        messageI18n: payload.messageI18n ?? { en: payload.message },
        playAudio: payload.severity === 'CRITICAL',
      }
    );
  }

  clearEmergencyBroadcast(broadcastId: string): Observable<EmergencyBroadcastDto> {
    return this.http.post<EmergencyBroadcastDto>(
      `${this.baseUrl}/announcements/${encodeURIComponent(broadcastId)}/clear`,
      {}
    );
  }

  getMisSummary(sitePublicId: string, businessDate: string): Observable<MisServiceRollup[]> {
    return this.http.get<MisServiceRollup[]>(
      `${this.baseUrl}/reports/sites/${encodeURIComponent(sitePublicId)}/summary`,
      { params: { businessDate } }
    );
  }

  downloadMisCsv(sitePublicId: string, businessDate: string): Observable<string> {
    return this.http.get(
      `${this.baseUrl}/reports/sites/${encodeURIComponent(sitePublicId)}/export.csv`,
      { params: { businessDate }, responseType: 'text' }
    );
  }

  exportMisReport(
    format: 'pdf' | 'xlsx' | 'docx' | 'csv',
    title: string,
    metrics: readonly Record<string, unknown>[]
  ): Observable<Blob> {
    return this.http.post(
      `${this.baseUrl}/reports/sla/export/${format}`,
      { title, metrics },
      { responseType: 'blob' }
    );
  }

  exportSiteLogicalBackup(sitePublicId: string): Observable<Record<string, unknown>> {
    return this.http.post<Record<string, unknown>>(
      `${this.baseUrl}/sites/${encodeURIComponent(sitePublicId)}/backup`,
      {}
    );
  }

  requestWsTicket(_channel?: string): Observable<WsTicketResponse> {
    return this.http.post<WsTicketResponse>(`${this.baseUrl}/ws/ticket`, {});
  }

  createSite(req: {
    code: string;
    name: string;
    ianaTimezone: string;
    businessDayRolloverTime?: string;
  }): Observable<SiteSummary> {
    return this.http.post<SiteSummary>(`${this.baseUrl}/sites`, req);
  }

  createService(
    sitePublicId: string,
    req: {
      code: string;
      namesI18n: Record<string, string>;
      tokenPrefix: string;
      slaWaitSec: number;
      slaServiceSec: number;
      internalHiddenOperator?: boolean;
      internalHiddenDisplay?: boolean;
    }
  ): Observable<ServiceCatalogItem> {
    return this.http.post<ServiceCatalogItem>(
      `${this.baseUrl}/sites/${encodeURIComponent(sitePublicId)}/services`,
      {
        internalHiddenOperator: false,
        internalHiddenDisplay: false,
        ...req,
      }
    );
  }

  createServicePoint(
    sitePublicId: string,
    req: {
      code: string;
      displayNameI18n: Record<string, string>;
      hardwareType: 'PC_BROWSER' | 'TABLET_PWA' | 'HEADLESS_HOST' | 'CALL_PAD';
      mappedServiceIds: readonly number[];
    }
  ): Observable<ServicePointSummary> {
    return this.http.post<ServicePointSummary>(
      `${this.baseUrl}/sites/${encodeURIComponent(sitePublicId)}/service-points`,
      req
    );
  }

  updateServicePointStatus(
    servicePointPublicId: string,
    status: 'ACTIVE' | 'IDLE' | 'PAUSED' | 'OFFLINE',
    breakReason?: string
  ): Observable<ServicePointSummary> {
    return this.http.patch<ServicePointSummary>(
      `${this.baseUrl}/service-points/${encodeURIComponent(servicePointPublicId)}/status`,
      { status, ...(breakReason ? { breakReason } : {}) }
    );
  }

  getLicenseStatus(): Observable<LicenseStatusDto> {
    return this.http.get<LicenseStatusDto>(`${this.baseUrl}/admin/license`);
  }

  listApiClients(): Observable<ApiClientDto[]> {
    return this.http.get<ApiClientDto[]>(`${this.baseUrl}/clients`);
  }

  registerApiClient(req: {
    name: string;
    ownerContact: string;
    environment: string;
    requestedScopes: readonly string[];
  }): Observable<ApiClientDto> {
    return this.http.post<ApiClientDto>(`${this.baseUrl}/clients`, req);
  }

  approveApiClient(publicId: string): Observable<ApiClientDto> {
    return this.http.post<ApiClientDto>(
      `${this.baseUrl}/clients/${encodeURIComponent(publicId)}/approve`,
      {}
    );
  }

  revokeApiClient(publicId: string, reason: string): Observable<ApiClientDto> {
    return this.http.post<ApiClientDto>(
      `${this.baseUrl}/clients/${encodeURIComponent(publicId)}/revoke`,
      { reason }
    );
  }

  getSiteFloorStatus(sitePublicId: string): Observable<FloorCounterStatusDto[]> {
    return this.http.get<FloorCounterStatusDto[]>(
      `${this.baseUrl}/sites/${encodeURIComponent(sitePublicId)}/floor-status`
    );
  }

  listFloorChat(sitePublicId: string, roomId = 'floor-general'): Observable<FloorChatMessageDto[]> {
    return this.http.get<FloorChatMessageDto[]>(
      `${this.baseUrl}/sites/${encodeURIComponent(sitePublicId)}/chat`,
      { params: { roomId } }
    );
  }

  postFloorChat(sitePublicId: string, body: string, roomId = 'floor-general'): Observable<FloorChatMessageDto> {
    return this.http.post<FloorChatMessageDto>(
      `${this.baseUrl}/sites/${encodeURIComponent(sitePublicId)}/chat`,
      { roomId, body }
    );
  }

  listWebhookDlq(): Observable<WebhookDlqDeliveryDto[]> {
    return this.http.get<WebhookDlqDeliveryDto[]>(`${this.baseUrl}/webhooks/deliveries/dlq`);
  }

  replayWebhookDlq(deliveryId: number): Observable<Record<string, unknown>> {
    return this.http.post<Record<string, unknown>>(
      `${this.baseUrl}/webhooks/deliveries/${deliveryId}/replay`,
      {}
    );
  }

  private normalizeTokenIssueResponse(raw: Record<string, unknown>): TokenIssueResponse {
    const stages = Array.isArray(raw['stages']) ? (raw['stages'] as Record<string, unknown>[]) : [];
    const firstStage = stages[0] ?? {};
    const pp = (raw['printPayload'] as Record<string, unknown>) ?? {};
    const waitSec = Number(pp['estimatedWaitSeconds'] ?? 60);
    const businessDate = String(raw['businessDate'] ?? new Date().toISOString().slice(0, 10));
    const locale = String(pp['language'] ?? raw['preferredLanguage'] ?? 'en');
    const tokenNumber = String(raw['tokenNumber'] ?? pp['tokenNumber'] ?? '');

    return {
      publicId: String(raw['publicId'] ?? ''),
      journeyPublicId: String(raw['journeyPublicId'] ?? raw['publicId'] ?? ''),
      stagePublicId: String(raw['stagePublicId'] ?? firstStage['publicId'] ?? ''),
      tokenNumber,
      businessDate,
      status: String(firstStage['status'] ?? raw['status'] ?? 'WAITING') as TokenIssueResponse['status'],
      printPayload: {
        tokenNumber,
        siteName: String(pp['siteName'] ?? 'oneQMS Service Center'),
        serviceName: String(pp['serviceName'] ?? pp['serviceLabel'] ?? ''),
        serviceLabel: String(pp['serviceLabel'] ?? pp['serviceName'] ?? ''),
        issuedAtUtc: String(raw['issuedAt'] ?? new Date().toISOString()),
        estimatedWaitMinutes: Math.max(1, Math.round(waitSec / 60)),
        estimatedWaitSeconds: waitSec,
        waitingAhead: Number(pp['waitingAhead'] ?? 0),
        qrCodeData: String(pp['qrCodeData'] ?? pp['qrPayload'] ?? `oneqms://token/${raw['publicId'] ?? tokenNumber}`),
        qrPayload: String(pp['qrPayload'] ?? pp['qrCodeData'] ?? ''),
        locale,
        language: locale,
        businessDate,
      },
    };
  }

  private normalizeStageSummary(raw: Record<string, unknown>): ActiveTokenSummary {
    const stages = Array.isArray(raw['stages']) ? (raw['stages'] as Record<string, unknown>[]) : [];
    const effective = stages.length > 0 ? stages[stages.length - 1] : raw;
    const stageId = String(effective['stagePublicId'] ?? effective['publicId'] ?? raw['publicId'] ?? '');
    return {
      publicId: stageId,
      stagePublicId: stageId,
      journeyPublicId: String(raw['journeyPublicId'] ?? raw['publicId'] ?? effective['journeyId'] ?? ''),
      tokenNumber: String(effective['tokenNumber'] ?? raw['tokenNumber'] ?? ''),
      serviceCode: String(effective['serviceCode'] ?? ''),
      servicePointCode: String(effective['servicePointCode'] ?? effective['serviceCode'] ?? ''),
      servicePointLabel: String(effective['servicePointLabel'] ?? effective['serviceCode'] ?? ''),
      status: String(effective['status'] ?? raw['journeyStatus'] ?? 'CALLED') as ActiveTokenSummary['status'],
      priorityLevel: Number(effective['priorityScore'] ?? effective['priorityLevel'] ?? 0),
      issuedAtUtc: String(effective['enqueuedAt'] ?? effective['issuedAtUtc'] ?? new Date().toISOString()),
      calledAtUtc: effective['calledAt'] ? String(effective['calledAt']) : undefined,
    };
  }

  private normalizeLanguageRequest(raw: Record<string, unknown>): LanguageChangeRequestDto {
    const langs = Array.isArray(raw['requestedLanguages'])
      ? (raw['requestedLanguages'] as string[])
      : [];
    const primary = String(langs[0] ?? raw['requestedLanguage'] ?? 'en');
    return {
      publicId: String(raw['publicId'] ?? ''),
      displayPublicId: String(raw['displayPublicId'] ?? ''),
      requestedLanguage: primary,
      requestedLanguages: langs.length > 0 ? langs : [primary],
      requestedBy: String(raw['requestedBy'] ?? ''),
      reason: String(raw['reason'] ?? ''),
      status: String(raw['status'] ?? 'PENDING') as LanguageChangeRequestDto['status'],
    };
  }
}
