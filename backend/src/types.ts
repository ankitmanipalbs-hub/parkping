export const CONTACT_MODES = ['PRIVATE', 'ASK_FIRST', 'DIRECT'] as const;
export type ContactMode = (typeof CONTACT_MODES)[number];

export const STICKER_STATUSES = ['ACTIVE', 'PAUSED', 'REVOKED'] as const;
export type StickerStatus = (typeof STICKER_STATUSES)[number];

export const CALL_REQUEST_STATES = ['NONE', 'PENDING', 'APPROVED', 'DENIED'] as const;
export type CallRequestState = (typeof CALL_REQUEST_STATES)[number];

export const SESSION_STATUSES = ['OPEN', 'CLOSED', 'BLOCKED'] as const;
export type SessionStatus = (typeof SESSION_STATUSES)[number];

export const ALERT_TYPES = ['CALLBACK_REQUEST', 'MESSAGE', 'CALL_ACCESS_REQUEST'] as const;
export type AlertType = (typeof ALERT_TYPES)[number];

export const URGENCIES = ['NORMAL', 'URGENT'] as const;
export type Urgency = (typeof URGENCIES)[number];

export const VEHICLE_TYPES = ['SEDAN', 'SUV', 'HATCHBACK', 'BIKE', 'EV', 'VAN', 'OTHER'] as const;
export type VehicleType = (typeof VEHICLE_TYPES)[number];

export const MESSAGE_SENDERS = ['SCANNER', 'OWNER', 'SYSTEM'] as const;
export type MessageSender = (typeof MESSAGE_SENDERS)[number];

export const PLATE_VISIBILITY_MODES = ['HIDDEN', 'MASKED', 'FULL'] as const;
export type PlateVisibility = (typeof PLATE_VISIBILITY_MODES)[number];

export const CHANNEL_VISIBILITY_MODES = ['HIDDEN', 'ASK_FIRST', 'DIRECT'] as const;
export type ChannelVisibility = (typeof CHANNEL_VISIBILITY_MODES)[number];

export const EMERGENCY_VISIBILITY_MODES = ['HIDDEN', 'DIRECT'] as const;
export type EmergencyVisibility = (typeof EMERGENCY_VISIBILITY_MODES)[number];

export interface ShareSettings {
  showOwnerName: boolean;
  showVehicleName: boolean;
  showPlate: PlateVisibility;
  showNote: boolean;
  showCommunityLabel: boolean;
  showPhoneCall: ChannelVisibility;
  showWhatsApp: ChannelVisibility;
  allowCallbackRequest: boolean;
  allowLiveChat: boolean;
  showEmergencyContact: EmergencyVisibility;
}

export const DEFAULT_SHARE_SETTINGS: ShareSettings = {
  showOwnerName: false,
  showVehicleName: true,
  showPlate: 'MASKED',
  showNote: true,
  showCommunityLabel: true,
  showPhoneCall: 'ASK_FIRST',
  showWhatsApp: 'ASK_FIRST',
  allowCallbackRequest: true,
  allowLiveChat: true,
  showEmergencyContact: 'HIDDEN',
};

export const QUICK_REASONS = [
  'Blocking exit',
  'Lights on',
  'Towing / Emergency',
  'Window open',
  'Minor scratch',
  'Other',
] as const;

export const URGENT_REASONS = new Set<string>([
  'towing / emergency',
  'minor scratch',
]);

export interface Env {
  DB: D1Database;
  ALLOWED_ORIGINS?: string;
  PUBLIC_WEB_BASE_URL?: string;
  FIREBASE_SERVICE_ACCOUNT_JSON?: string;
}

export interface ContactActions {
  telUrl?: string;
  whatsappUrl?: string;
}

export interface OwnerRow {
  id: string;
  display_name: string;
  token_hash: string;
  recovery_code_hash: string;
  fcm_token: string | null;
  created_at: number;
  updated_at: number;
}

export interface StickerRow {
  id: string;
  owner_id: string;
  display_name: string;
  plate_text: string;
  show_plate: number;
  vehicle_type: VehicleType;
  note: string;
  community_label: string;
  phone_e164: string;
  whatsapp_e164: string;
  emergency_phone_e164: string;
  owner_display_name: string;
  contact_mode: ContactMode;
  share_settings_json: string;
  status: StickerStatus;
  created_at: number;
  updated_at: number;
}

export interface SessionRow {
  id: string;
  sticker_id: string;
  owner_id: string;
  token_hash: string;
  alert_type: AlertType;
  reason: string;
  urgency: Urgency;
  scanner_name: string;
  callback_phone: string;
  status: SessionStatus;
  call_request_state: CallRequestState;
  grant_expires_at: number | null;
  created_at: number;
  updated_at: number;
}

export interface MessageRow {
  id: string;
  session_id: string;
  sender: MessageSender;
  text: string;
  created_at: number;
}

export interface RateLimitRow {
  bucket_key: string;
  window_start: number;
  count: number;
  updated_at: number;
}

export interface PublicMessage {
  id: string;
  sender: MessageSender;
  text: string;
  createdAt: number;
}

export interface FcmAlertPayload {
  alertType: AlertType;
  urgency: Urgency;
  stickerId: string;
  sessionId: string;
  vehicleName: string;
  plateText: string;
  reason: string;
  messagePreview: string;
  callbackPhone: string;
  scannerName: string;
}

export function computeUrgency(reason: string): Urgency {
  return URGENT_REASONS.has(reason.trim().toLowerCase()) ? 'URGENT' : 'NORMAL';
}

function isEnumValue<T extends readonly string[]>(list: T, value: unknown): value is T[number] {
  return typeof value === 'string' && list.includes(value);
}

export function channelVisibilityFromContactMode(contactMode: ContactMode): ChannelVisibility {
  if (contactMode === 'DIRECT') return 'DIRECT';
  if (contactMode === 'ASK_FIRST') return 'ASK_FIRST';
  return 'HIDDEN';
}

export function deriveContactMode(shareSettings: ShareSettings): ContactMode {
  if (shareSettings.showPhoneCall === 'DIRECT' || shareSettings.showWhatsApp === 'DIRECT') {
    return 'DIRECT';
  }
  if (shareSettings.showPhoneCall === 'ASK_FIRST' || shareSettings.showWhatsApp === 'ASK_FIRST') {
    return 'ASK_FIRST';
  }
  return 'PRIVATE';
}

export function sanitizeShareSettings(
  input: unknown,
  fallback: ShareSettings = DEFAULT_SHARE_SETTINGS
): ShareSettings {
  if (!input || typeof input !== 'object' || Array.isArray(input)) {
    return { ...fallback };
  }
  const obj = input as Record<string, unknown>;
  return {
    showOwnerName:
      typeof obj.showOwnerName === 'boolean' ? obj.showOwnerName : fallback.showOwnerName,
    showVehicleName:
      typeof obj.showVehicleName === 'boolean' ? obj.showVehicleName : fallback.showVehicleName,
    showPlate: isEnumValue(PLATE_VISIBILITY_MODES, obj.showPlate)
      ? obj.showPlate
      : fallback.showPlate,
    showNote: typeof obj.showNote === 'boolean' ? obj.showNote : fallback.showNote,
    showCommunityLabel:
      typeof obj.showCommunityLabel === 'boolean'
        ? obj.showCommunityLabel
        : fallback.showCommunityLabel,
    showPhoneCall: isEnumValue(CHANNEL_VISIBILITY_MODES, obj.showPhoneCall)
      ? obj.showPhoneCall
      : fallback.showPhoneCall,
    showWhatsApp: isEnumValue(CHANNEL_VISIBILITY_MODES, obj.showWhatsApp)
      ? obj.showWhatsApp
      : fallback.showWhatsApp,
    allowCallbackRequest:
      typeof obj.allowCallbackRequest === 'boolean'
        ? obj.allowCallbackRequest
        : fallback.allowCallbackRequest,
    allowLiveChat:
      typeof obj.allowLiveChat === 'boolean' ? obj.allowLiveChat : fallback.allowLiveChat,
    showEmergencyContact: isEnumValue(EMERGENCY_VISIBILITY_MODES, obj.showEmergencyContact)
      ? obj.showEmergencyContact
      : fallback.showEmergencyContact,
  };
}

/**
 * Resolves effective ShareSettings for a sticker row, falling back to legacy
 * contact_mode and show_plate columns when share_settings_json is unset.
 */
export function resolveShareSettings(
  sticker: Pick<StickerRow, 'share_settings_json' | 'contact_mode' | 'show_plate'>
): ShareSettings {
  const legacyChannel = channelVisibilityFromContactMode(sticker.contact_mode);
  const legacyFallback: ShareSettings = {
    ...DEFAULT_SHARE_SETTINGS,
    showPlate: sticker.show_plate === 1 ? 'FULL' : 'MASKED',
    showPhoneCall: legacyChannel,
    showWhatsApp: legacyChannel,
  };

  if (!sticker.share_settings_json || !sticker.share_settings_json.trim()) {
    return legacyFallback;
  }

  try {
    const parsed: unknown = JSON.parse(sticker.share_settings_json);
    return sanitizeShareSettings(parsed, legacyFallback);
  } catch {
    return legacyFallback;
  }
}
