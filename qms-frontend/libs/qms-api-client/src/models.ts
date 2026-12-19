export type LayoutPreset =
  | 'FULL_TOKEN_GRID'
  | 'SPLIT_LEFT_TOKENS_RIGHT_VIDEO'
  | 'SPLIT_TOP_NOW_CALLING_BOTTOM_GRID'
  | 'PORTRAIT_VERTICAL';

export type StageStatus =
  | 'CREATED'
  | 'WAITING'
  | 'CALLED'
  | 'SERVING'
  | 'ON_HOLD'
  | 'SKIPPED'
  | 'TRANSFERRED'
  | 'FORWARDED'
  | 'COMPLETED'
  | 'NO_SHOW'
  | 'CANCELLED'
  | 'EXPIRED';

export interface SiteSummary {
  readonly id: number;
  readonly publicId: string;
  readonly tenantId: number;
  readonly code: string;
  readonly name: string;
  readonly ianaTimezone: string;
  readonly businessDayRolloverTime: string;
  readonly active: boolean;
}

export interface ServiceCatalogItem {
  readonly id: number;
  readonly publicId: string;
  readonly code: string;
  readonly namesI18n: Record<string, string>;
  readonly tokenPrefix: string;
  readonly slaWaitSec: number;
  readonly slaServiceSec: number;
  readonly active: boolean;
}

export interface ServicePointSummary {
  readonly id: number;
  readonly publicId: string;
  readonly code: string;
  readonly displayNameI18n: Record<string, string>;
  readonly hardwareType: string;
  readonly status: 'ACTIVE' | 'IDLE' | 'PAUSED' | 'OFFLINE';
  readonly breakReason?: string | null;
}

export interface PrintPayload {
  readonly tokenNumber: string;
  readonly siteName?: string;
  readonly serviceName?: string;
  readonly serviceLabel?: string;
  readonly issuedAtUtc?: string;
  readonly estimatedWaitMinutes?: number;
  readonly estimatedWaitSeconds?: number;
  readonly waitingAhead?: number;
  readonly qrCodeData?: string;
  readonly qrPayload?: string;
  readonly promotionalFooter?: string;
  readonly locale?: string;
  readonly language?: string;
  readonly businessDate?: string;
}

export interface TokenIssueRequest {
  readonly sitePublicId: string;
  readonly servicePublicId: string;
  readonly serviceIds?: readonly string[];
  readonly preferredLanguage?: string;
  readonly categoryWeight?: number;
  readonly sourceChannel?: string;
  readonly externalRef?: string;
  readonly numberScope?: 'SERVICE' | 'SITE' | 'GLOBAL';
  readonly roaming?: boolean;
}

export interface TokenIssueResponse {
  readonly publicId?: string;
  readonly journeyPublicId: string;
  readonly stagePublicId: string;
  readonly tokenNumber: string;
  readonly businessDate: string;
  readonly status: StageStatus;
  readonly printPayload: PrintPayload;
}

export interface OperatorCallNextRequest {
  readonly sitePublicId: string;
  readonly servicePointPublicId: string;
  readonly completeCurrent?: boolean;
  readonly overrideLanguage?: string;
  readonly actedBy?: string;
}

export interface ActiveTokenSummary {
  readonly publicId?: string;
  readonly stagePublicId: string;
  readonly journeyPublicId: string;
  readonly tokenNumber: string;
  readonly serviceCode: string;
  readonly servicePointCode?: string;
  readonly servicePointLabel: string;
  readonly status: StageStatus;
  readonly priorityLevel: number;
  readonly calledLanguage?: string;
  readonly overrideLanguage?: string;
  readonly audioUrl?: string;
  readonly issuedAtUtc: string;
  readonly calledAtUtc?: string;
}

export interface DisplaySectionConfig {
  readonly sectionKey: string;
  readonly title: string;
  readonly servicePointCodes: readonly string[];
  readonly maxVisibleTokens: number;
}

export interface DisplayUnitProfile {
  readonly publicId: string;
  readonly displayCode: string;
  readonly name: string;
  readonly layoutPreset: LayoutPreset;
  readonly defaultLanguage: string;
  readonly syncedLanguages?: readonly string[];
  readonly audioEnabled: boolean;
  readonly sections: readonly DisplaySectionConfig[];
}

export interface LanguageChangeRequestDto {
  readonly publicId: string;
  readonly displayPublicId: string;
  readonly requestedLanguage: string;
  readonly requestedLanguages?: readonly string[];
  readonly requestedBy: string;
  readonly reason: string;
  readonly status: 'PENDING' | 'APPROVED' | 'REJECTED';
}

export interface SignagePlaylistItem {
  readonly mediaPublicId: string;
  readonly title: string;
  readonly mimeType: string;
  readonly durationSeconds: number;
  readonly hqMandatoryLocked: boolean;
  readonly mutedByDefault: boolean;
  readonly streamUrl: string;
}

export interface EmergencyBroadcastDto {
  readonly publicId?: string;
  readonly active: boolean;
  readonly message: string;
  readonly messageI18n?: Record<string, string>;
  readonly severity: 'INFO' | 'WARNING' | 'CRITICAL';
  readonly issuedAtUtc: string;
}

export interface GlobalTokenModeState {
  readonly enabled: boolean;
  readonly scope: 'SITE' | 'TENANT';
  readonly decision?: string;
  readonly scheduledForNextRollover: boolean;
  readonly activeTokenCount: number;
}

export interface MisServiceRollup {
  readonly serviceCode: string;
  readonly serviceName?: string;
  readonly tokensIssued?: number;
  readonly issuedCount: number;
  readonly tokensCompleted?: number;
  readonly completedCount: number;
  readonly tokensSkipped?: number;
  readonly noShowCount: number;
  readonly avgWaitSec?: number;
  readonly avgWaitSeconds: number;
  readonly maxWaitSec?: number;
  readonly avgServiceSec?: number;
  readonly avgServiceSeconds: number;
  readonly maxServiceSec?: number;
  readonly benchmarkWaitSec?: number;
  readonly slaTargetWaitSeconds: number;
  readonly waitSlaBreachedHighlightRed?: boolean;
  readonly slaBreached: boolean;
}

export interface WsTicketResponse {
  readonly ticket: string;
  readonly expiresInSeconds: number;
  /** Authoritative backend field from WsTicketController */
  readonly wsEndpoint: string;
  readonly supportedSubProtocols?: readonly string[];
  /** Optional alias for legacy callers */
  readonly wsUrl?: string;
}

export interface WsEnvelope<T = unknown> {
  readonly v?: number;
  readonly protocol?: 'qms.v1' | 'qms.v1.compact';
  readonly eventId?: string;
  readonly channel?: string;
  readonly seq: number;
  readonly type?: string;
  readonly eventType:
    | 'STATE_SNAPSHOT'
    | 'TOKEN_CALLED'
    | 'TOKEN_UPDATED'
    | 'DISPLAY_CONFIG_UPDATED'
    | 'EMERGENCY_BROADCAST'
    | 'RESYNC_REQUIRED';
  readonly ts?: string;
  readonly timestampUtc: string;
  readonly payload: T;
}

export interface ProblemDetail {
  readonly type: string;
  readonly title: string;
  readonly status: number;
  readonly detail: string;
  readonly errorCode?: string;
  readonly traceId?: string;
}

export interface FloorCounterStatusDto {
  readonly servicePointPublicId: string;
  readonly code: string;
  readonly displayName: string;
  readonly status: 'ACTIVE' | 'IDLE' | 'PAUSED' | 'OFFLINE';
  readonly currentTokenNumber: string | null;
  readonly waitingCount: number;
  readonly maxWaitSeconds: number;
  readonly slaWaitSeconds: number;
  readonly slaBreached: boolean;
}

export interface FloorChatMessageDto {
  readonly id: number;
  readonly tenantId: number;
  readonly siteId: number;
  readonly roomId: string;
  readonly senderId: string;
  readonly senderRole: string;
  readonly body: string;
  readonly sentAt: string;
}

export interface ApiClientDto {
  readonly id: number;
  readonly publicId: string;
  readonly name: string;
  readonly ownerContact: string;
  readonly environment: string;
  readonly status: 'PENDING' | 'ACTIVE' | 'SUSPENDED' | 'REVOKED';
  readonly requestedScopes: readonly string[];
  readonly approvedScopes?: readonly string[];
  readonly createdBy?: string;
}

export interface LicenseStatusDto {
  readonly tenantId: number;
  readonly state: 'ACTIVE' | 'GRACE_PERIOD_WARNING' | 'EXPIRED_EXPANSION_BLOCKED' | 'CLOCK_ANOMALY_WARNING';
  readonly enforced: boolean;
  readonly maxSites: number;
  readonly maxActiveServicePoints: number;
  readonly enabledFeatures: readonly string[];
  readonly validUntil: string | null;
  readonly graceDays: number;
  readonly lastSeenUtc: string | null;
}

export interface WebhookDlqDeliveryDto {
  readonly deliveryId: number;
  readonly subscriptionId: number;
  readonly eventId: string;
  readonly eventType: string;
  readonly targetUrl: string;
  readonly attemptCount: number;
  readonly lastHttpStatus: number | null;
  readonly createdAt: string;
}
