export type ContactMode = 'PRIVATE' | 'ASK_FIRST' | 'DIRECT';
export type StickerStatus = 'ACTIVE' | 'PAUSED' | 'REVOKED';
export type CallRequestState = 'NONE' | 'PENDING' | 'APPROVED' | 'DENIED';
export type AlertType = 'CALLBACK_REQUEST' | 'MESSAGE' | 'CALL_ACCESS_REQUEST';
export type VehicleType = 'SEDAN' | 'SUV' | 'HATCHBACK' | 'BIKE' | 'EV' | 'VAN';
export type PlateVisibility = 'HIDDEN' | 'MASKED' | 'FULL';
export type ChannelVisibility = 'HIDDEN' | 'ASK_FIRST' | 'DIRECT';
export type EmergencyVisibility = 'HIDDEN' | 'DIRECT';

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

export interface DirectActions {
  telUrl?: string;
  whatsappUrl?: string;
}

export interface StickerInfo {
  stickerId: string;
  ownerDisplayName?: string | null;
  displayName?: string | null;
  plateText?: string | null;
  showPlate: boolean;
  vehicleType: VehicleType | string;
  note?: string | null;
  communityLabel?: string | null;
  status: StickerStatus;
  contactMode: ContactMode;
  shareSettings?: Partial<ShareSettings>;
  quickReasons: string[];
  directActions?: DirectActions;
  emergencyTelUrl?: string | null;
}

export interface AlertMessage {
  id: string;
  sender: 'SCANNER' | 'OWNER' | 'SYSTEM';
  text: string;
  createdAt: string | number;
}

export interface CreateAlertRequest {
  alertType: AlertType;
  reason: string;
  message: string;
  scannerName?: string;
  callbackPhone?: string;
  website?: string;
}

export interface CreateAlertResponse {
  sessionId: string;
  sessionToken: string;
  status: string;
  callRequestState: CallRequestState;
  messages: AlertMessage[];
}

export interface SessionState {
  sessionId: string;
  stickerId: string;
  reason: string;
  status: string;
  callRequestState: CallRequestState;
  grantExpiresAt?: string | number | null;
  callbackPhone?: string | null;
  approvedActions?: DirectActions;
  messages: AlertMessage[];
}

export interface SendMessageResponse {
  message: AlertMessage;
}

export interface RequestCallResponse {
  callRequestState: CallRequestState;
}

export interface SavedSession {
  sessionId: string;
  sessionToken: string;
  reason: string;
  alertType: AlertType;
  callbackPhone?: string;
  scannerName?: string;
  createdAt: number;
}

export const DEFAULT_QUICK_REASONS = [
  'Blocking exit',
  'Lights on',
  'Towing / Emergency',
  'Window open',
  'Minor scratch',
  'Other',
] as const;

export const QUICK_FOLLOWUPS = [
  'I am standing near the car',
  'Please move in 5 mins',
  'Thank you!',
  'Still waiting here',
] as const;
