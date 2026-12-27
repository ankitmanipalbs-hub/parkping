import {
  DEFAULT_SHARE_SETTINGS,
  type ChannelVisibility,
  type ContactMode,
  type SavedSession,
  type ShareSettings,
  type StickerInfo,
  type StickerStatus,
} from './types.ts';

export interface ParsedRoute {
  stickerId: string | null;
  isDemo: boolean;
  demoMode?: ContactMode;
  demoStatus?: StickerStatus;
  apiBaseOverride?: string;
}

const VALID_MODES = new Set<ContactMode>(['PRIVATE', 'ASK_FIRST', 'DIRECT']);
const VALID_STATUSES = new Set<StickerStatus>(['ACTIVE', 'PAUSED', 'REVOKED']);

export function parseRoute(pathname: string, search: string): ParsedRoute {
  const params = new URLSearchParams(search);
  const isDemo = params.get('demo') === '1' || params.get('demo') === 'true';

  const modeRaw = (params.get('mode') || '').toUpperCase() as ContactMode;
  const demoMode = VALID_MODES.has(modeRaw) ? modeRaw : undefined;

  const statusRaw = (params.get('status') || '').toUpperCase() as StickerStatus;
  const demoStatus = VALID_STATUSES.has(statusRaw) ? statusRaw : undefined;

  const apiBaseOverride = params.get('api')?.trim() || undefined;

  // 1) Support /s/:stickerId (and optional subpath prefix like /parkping/s/:stickerId)
  const pathMatch = pathname.match(/\/s\/([^/?#]+)\/?$/);
  if (pathMatch && pathMatch[1]) {
    return {
      stickerId: safeDecode(pathMatch[1]),
      isDemo,
      demoMode,
      demoStatus,
      apiBaseOverride,
    };
  }

  // 2) Support ?id=:stickerId for GitHub Pages / static hosts without rewrites
  const queryId = params.get('id')?.trim();
  if (queryId) {
    return {
      stickerId: queryId,
      isDemo,
      demoMode,
      demoStatus,
      apiBaseOverride,
    };
  }

  // 3) Demo mode without explicit ID uses a friendly showcase sticker ID
  if (isDemo) {
    return {
      stickerId: 'demo-city-4821',
      isDemo: true,
      demoMode,
      demoStatus,
      apiBaseOverride,
    };
  }

  return {
    stickerId: null,
    isDemo: false,
    demoMode,
    demoStatus,
    apiBaseOverride,
  };
}

function safeDecode(value: string): string {
  try {
    return decodeURIComponent(value).trim();
  } catch {
    return value.trim();
  }
}

export function resolveShareSettings(sticker: Pick<StickerInfo, 'contactMode' | 'showPlate' | 'shareSettings'>): ShareSettings {
  const modeFallback: ChannelVisibility =
    sticker.contactMode === 'DIRECT'
      ? 'DIRECT'
      : sticker.contactMode === 'PRIVATE'
        ? 'HIDDEN'
        : 'ASK_FIRST';

  const partial = sticker.shareSettings;
  return {
    showOwnerName: partial?.showOwnerName ?? DEFAULT_SHARE_SETTINGS.showOwnerName,
    showVehicleName: partial?.showVehicleName ?? DEFAULT_SHARE_SETTINGS.showVehicleName,
    showPlate: partial?.showPlate ?? (sticker.showPlate ? 'MASKED' : 'HIDDEN'),
    showNote: partial?.showNote ?? DEFAULT_SHARE_SETTINGS.showNote,
    showCommunityLabel: partial?.showCommunityLabel ?? DEFAULT_SHARE_SETTINGS.showCommunityLabel,
    showPhoneCall: partial?.showPhoneCall ?? modeFallback,
    showWhatsApp: partial?.showWhatsApp ?? modeFallback,
    allowCallbackRequest: partial?.allowCallbackRequest ?? DEFAULT_SHARE_SETTINGS.allowCallbackRequest,
    allowLiveChat: partial?.allowLiveChat ?? DEFAULT_SHARE_SETTINGS.allowLiveChat,
    showEmergencyContact: partial?.showEmergencyContact ?? DEFAULT_SHARE_SETTINGS.showEmergencyContact,
  };
}

export function shareSettingsFromMode(mode: ContactMode): Partial<ShareSettings> {
  if (mode === 'PRIVATE') {
    return {
      showPhoneCall: 'HIDDEN',
      showWhatsApp: 'HIDDEN',
      allowCallbackRequest: true,
      allowLiveChat: true,
    };
  }
  if (mode === 'DIRECT') {
    return {
      showPhoneCall: 'DIRECT',
      showWhatsApp: 'DIRECT',
      allowCallbackRequest: true,
      allowLiveChat: true,
    };
  }
  return {
    showPhoneCall: 'ASK_FIRST',
    showWhatsApp: 'ASK_FIRST',
    allowCallbackRequest: true,
    allowLiveChat: true,
  };
}

export interface NormalizedPhone {
  valid: boolean;
  digits10: string;
  e164: string;
  display: string;
  error?: string;
}

/**
 * Validates and normalizes an Indian 10-digit mobile number (+91 default prefix).
 * Accepts "9876543210", "+91 98765 43210", "09876543210", "919876543210".
 */
export function normalizeIndianPhone(input: string): NormalizedPhone {
  const cleaned = input.replace(/[^\d+]/g, '');
  let digits = cleaned.replace(/\D/g, '');

  if (digits.length === 12 && digits.startsWith('91')) {
    digits = digits.slice(2);
  } else if (digits.length === 11 && digits.startsWith('0')) {
    digits = digits.slice(1);
  }

  if (digits.length === 0) {
    return {
      valid: false,
      digits10: '',
      e164: '',
      display: '',
      error: 'Enter your 10-digit mobile number so the owner can call back.',
    };
  }

  if (digits.length !== 10) {
    return {
      valid: false,
      digits10: digits,
      e164: '',
      display: digits,
      error: `Enter all 10 digits (${digits.length}/10 entered).`,
    };
  }

  if (!/^[6-9]/.test(digits)) {
    return {
      valid: false,
      digits10: digits,
      e164: '',
      display: `+91 ${digits.slice(0, 5)} ${digits.slice(5)}`,
      error: 'Indian mobile numbers start with 6, 7, 8, or 9.',
    };
  }

  return {
    valid: true,
    digits10: digits,
    e164: `+91${digits}`,
    display: `+91 ${digits.slice(0, 5)} ${digits.slice(5)}`,
  };
}

export function isUrgentReason(reason: string): boolean {
  const r = reason.toLowerCase();
  return r.includes('towing') || r.includes('emergency') || r.includes('scratch') || r.includes('damage');
}

export function escapeHtml(str: string): string {
  return str
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

export function formatTime(input: string | number): string {
  const date = typeof input === 'number' ? new Date(input) : new Date(input);
  if (Number.isNaN(date.getTime())) return 'Just now';

  const diffMs = Date.now() - date.getTime();
  if (diffMs >= 0 && diffMs < 45_000) return 'Just now';

  return date.toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
}

export function formatCountdown(expiresAt?: string | number | null): string | null {
  if (!expiresAt) return null;
  const target = typeof expiresAt === 'number' ? expiresAt : Date.parse(expiresAt);
  if (Number.isNaN(target)) return null;

  const remainingMs = target - Date.now();
  if (remainingMs <= 0) return 'Expired';

  const totalSec = Math.ceil(remainingMs / 1000);
  const mins = Math.floor(totalSec / 60);
  const secs = totalSec % 60;
  return `${mins}:${secs.toString().padStart(2, '0')}`;
}

export function isGrantActive(expiresAt?: string | number | null): boolean {
  if (!expiresAt) return true;
  const target = typeof expiresAt === 'number' ? expiresAt : Date.parse(expiresAt);
  if (Number.isNaN(target)) return false;
  return target > Date.now();
}

export function appendWhatsappReason(url: string, reason: string, plateText?: string | null): string {
  try {
    const parsed = new URL(url);
    if (!parsed.searchParams.has('text')) {
      const target = plateText ? ` (${plateText})` : '';
      parsed.searchParams.set(
        'text',
        `Hi, I scanned your ParkPing sticker${target}. Issue: ${reason}.`
      );
    }
    return parsed.toString();
  } catch {
    return url;
  }
}

export function formatStatusLabel(status: StickerStatus): string {
  switch (status) {
    case 'ACTIVE':
      return 'Live';
    case 'PAUSED':
      return 'Paused';
    case 'REVOKED':
      return 'Disabled';
  }
}

const STORAGE_PREFIX = 'parkping_session_v1:';

export function loadSavedSession(stickerId: string): SavedSession | null {
  try {
    const raw = window.localStorage.getItem(STORAGE_PREFIX + stickerId);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as SavedSession;
    // Ignore stale sessions older than 12 hours
    if (!parsed.sessionId || !parsed.sessionToken || Date.now() - parsed.createdAt > 12 * 3600 * 1000) {
      window.localStorage.removeItem(STORAGE_PREFIX + stickerId);
      return null;
    }
    return parsed;
  } catch {
    return null;
  }
}

export function saveSession(stickerId: string, session: SavedSession): void {
  try {
    window.localStorage.setItem(STORAGE_PREFIX + stickerId, JSON.stringify(session));
  } catch {
    // Ignore storage quota errors in private browsing
  }
}

export function clearSavedSession(stickerId: string): void {
  try {
    window.localStorage.removeItem(STORAGE_PREFIX + stickerId);
  } catch {
    // Ignore
  }
}
