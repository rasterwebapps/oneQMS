import en from './locales/en.json';
import hi from './locales/hi.json';
import kn from './locales/kn.json';
import ml from './locales/ml.json';
import ta from './locales/ta.json';
import te from './locales/te.json';

export const LAUNCH_LOCALES = ['en', 'ta', 'hi', 'ml', 'te', 'kn'] as const;
export type LaunchLocale = (typeof LAUNCH_LOCALES)[number];
export const DEFAULT_FALLBACK_LOCALE: LaunchLocale = 'en';

export type MessageKey = keyof typeof en;
export type LocaleBundle = Record<string, string>;

export const LOCALE_DISPLAY_NAMES: Record<LaunchLocale, string> = {
  en: 'English',
  ta: 'தமிழ்',
  hi: 'हिन्दी',
  ml: 'മലയാളം',
  te: 'తెలుగు',
  kn: 'ಕನ್ನಡ',
};

const BUNDLES: Record<LaunchLocale, LocaleBundle> = { en, ta, hi, ml, te, kn };

export function isSupportedLocale(locale: string | null | undefined): locale is LaunchLocale {
  return !!locale && (LAUNCH_LOCALES as readonly string[]).includes(locale.toLowerCase());
}

export function normalizeLocale(locale: string | null | undefined): LaunchLocale {
  if (!locale) return DEFAULT_FALLBACK_LOCALE;
  const base = locale.trim().toLowerCase().split(/[-_]/)[0];
  return isSupportedLocale(base) ? base : DEFAULT_FALLBACK_LOCALE;
}

export function getBundle(locale: string | null | undefined): LocaleBundle {
  return BUNDLES[normalizeLocale(locale)];
}

/**
 * Zero-error English fallback lookup (DEC-04).
 * Never throws on missing locale or key.
 */
export function resolveLabel(
  localeOrBundle: string | LocaleBundle | undefined,
  key: MessageKey
): string {
  const bundle =
    typeof localeOrBundle === 'string' ? getBundle(localeOrBundle) : localeOrBundle;
  return bundle?.[key] ?? en[key] ?? String(key);
}

/**
 * Enforces GAP-01 display + voice language synchronization on every TDU.
 * If an operator supplied a single-call override, both display highlight text
 * and spoken voice language switch together for that single call.
 */
export interface SynchronizedCallLanguage {
  readonly effectiveLocale: LaunchLocale;
  readonly voiceLocale: LaunchLocale;
  readonly isSingleCallOverride: boolean;
}

export function resolveSynchronizedDisplayAndVoice(
  tduDefaultLocale: string | null | undefined,
  singleCallOverrideLocale?: string | null
): SynchronizedCallLanguage {
  if (singleCallOverrideLocale && singleCallOverrideLocale.trim().length > 0) {
    const resolved = normalizeLocale(singleCallOverrideLocale);
    return {
      effectiveLocale: resolved,
      voiceLocale: resolved,
      isSingleCallOverride: true,
    };
  }
  const base = normalizeLocale(tduDefaultLocale);
  return {
    effectiveLocale: base,
    voiceLocale: base,
    isSingleCallOverride: false,
  };
}
