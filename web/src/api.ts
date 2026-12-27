import {
  DEFAULT_QUICK_REASONS,
  DEFAULT_SHARE_SETTINGS,
  type AlertMessage,
  type CallRequestState,
  type ContactMode,
  type CreateAlertRequest,
  type CreateAlertResponse,
  type DirectActions,
  type RequestCallResponse,
  type SendMessageResponse,
  type SessionState,
  type ShareSettings,
  type StickerInfo,
  type StickerStatus,
} from './types.ts';
import { shareSettingsFromMode } from './utils.ts';

export class ApiError extends Error {
  status: number;
  constructor(message: string, status: number) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
  }
}

export interface IParkPingClient {
  isDemo: boolean;
  getSticker(stickerId: string): Promise<StickerInfo>;
  createAlert(stickerId: string, payload: CreateAlertRequest): Promise<CreateAlertResponse>;
  getSession(sessionId: string, token: string): Promise<SessionState>;
  sendMessage(sessionId: string, token: string, text: string): Promise<SendMessageResponse>;
  requestCall(sessionId: string, token: string, note?: string): Promise<RequestCallResponse>;
  setDemoConfig?(config: {
    contactMode?: ContactMode;
    status?: StickerStatus;
    shareSettings?: Partial<ShareSettings>;
  }): void;
  getDemoShareSettings?(): ShareSettings;
  resetDemo?(): void;
}

function normalizeMessage(raw: Partial<AlertMessage> & Record<string, unknown>, idx: number): AlertMessage {
  const senderRaw = String(raw.sender ?? raw.senderRole ?? raw.role ?? 'SYSTEM').toUpperCase();
  const sender: AlertMessage['sender'] =
    senderRaw === 'OWNER' ? 'OWNER' : senderRaw === 'SCANNER' ? 'SCANNER' : 'SYSTEM';
  return {
    id: String(raw.id ?? `msg-${idx}-${Date.now()}`),
    sender,
    text: String(raw.text ?? raw.body ?? raw.message ?? ''),
    createdAt: (raw.createdAt ?? raw.created_at ?? Date.now()) as string | number,
  };
}

export function resolveApiBaseUrl(override?: string): string {
  if (override) return override.replace(/\/+$/, '');
  try {
    const envBase = (import.meta as { env?: Record<string, string | undefined> }).env?.VITE_API_BASE;
    if (envBase) return envBase.replace(/\/+$/, '');
  } catch {
    // Ignore outside Vite runtime (e.g. Node unit tests)
  }
  return '';
}

export class HttpApiClient implements IParkPingClient {
  isDemo = false;
  private baseUrl: string;

  constructor(baseUrl = '') {
    this.baseUrl = baseUrl.replace(/\/+$/, '');
  }

  private async request<T>(path: string, init?: RequestInit): Promise<T> {
    const headers: Record<string, string> = {
      Accept: 'application/json',
      ...(init?.body ? { 'Content-Type': 'application/json' } : {}),
    };

    const res = await fetch(`${this.baseUrl}${path}`, {
      ...init,
      headers: { ...headers, ...(init?.headers as Record<string, string> | undefined) },
    });

    let body: Record<string, unknown> | null = null;
    try {
      body = (await res.json()) as Record<string, unknown>;
    } catch {
      body = null;
    }

    if (!res.ok) {
      const msg =
        (typeof body?.error === 'string' && body.error) ||
        (typeof body?.message === 'string' && body.message) ||
        (res.status === 404
          ? 'This ParkPing sticker was not found.'
          : res.status === 429
            ? 'Too many alerts sent recently. Please wait a couple of minutes.'
            : 'Unable to reach ParkPing right now. Please try again.');
      throw new ApiError(msg, res.status);
    }

    return body as T;
  }

  async getSticker(stickerId: string): Promise<StickerInfo> {
    const data = await this.request<Partial<StickerInfo>>(
      `/api/stickers/${encodeURIComponent(stickerId)}`
    );
    return {
      stickerId: data.stickerId ?? stickerId,
      ownerDisplayName: data.ownerDisplayName ?? null,
      displayName: data.displayName ?? null,
      plateText: data.plateText ?? null,
      showPlate:
        data.shareSettings?.showPlate !== undefined
          ? data.shareSettings.showPlate !== 'HIDDEN'
          : Boolean(data.showPlate),
      vehicleType: data.vehicleType ?? 'SEDAN',
      note: data.note ?? null,
      communityLabel: data.communityLabel ?? null,
      status: data.status ?? 'ACTIVE',
      contactMode: data.contactMode ?? 'ASK_FIRST',
      shareSettings: data.shareSettings,
      quickReasons:
        Array.isArray(data.quickReasons) && data.quickReasons.length > 0
          ? data.quickReasons
          : [...DEFAULT_QUICK_REASONS],
      directActions: data.directActions,
      emergencyTelUrl: data.emergencyTelUrl ?? null,
    };
  }

  async createAlert(stickerId: string, payload: CreateAlertRequest): Promise<CreateAlertResponse> {
    const data = await this.request<Record<string, unknown>>(
      `/api/stickers/${encodeURIComponent(stickerId)}/alerts`,
      {
        method: 'POST',
        body: JSON.stringify(payload),
      }
    );
    const messages = Array.isArray(data.messages)
      ? data.messages.map((m, i) => normalizeMessage(m as Record<string, unknown>, i))
      : [];
    return {
      sessionId: String(data.sessionId ?? ''),
      sessionToken: String(data.sessionToken ?? ''),
      status: String(data.status ?? 'OPEN'),
      callRequestState: (data.callRequestState as CallRequestState) ?? 'NONE',
      messages,
    };
  }

  async getSession(sessionId: string, token: string): Promise<SessionState> {
    const data = await this.request<Record<string, unknown>>(
      `/api/sessions/${encodeURIComponent(sessionId)}?token=${encodeURIComponent(token)}`
    );
    const messages = Array.isArray(data.messages)
      ? data.messages.map((m, i) => normalizeMessage(m as Record<string, unknown>, i))
      : [];
    return {
      sessionId: String(data.sessionId ?? sessionId),
      stickerId: String(data.stickerId ?? ''),
      reason: String(data.reason ?? ''),
      status: String(data.status ?? 'OPEN'),
      callRequestState: (data.callRequestState as CallRequestState) ?? 'NONE',
      grantExpiresAt: (data.grantExpiresAt ?? null) as string | number | null,
      callbackPhone: (data.callbackPhone ?? null) as string | null,
      approvedActions: data.approvedActions as SessionState['approvedActions'],
      messages,
    };
  }

  async sendMessage(sessionId: string, token: string, text: string): Promise<SendMessageResponse> {
    const data = await this.request<Record<string, unknown>>(
      `/api/sessions/${encodeURIComponent(sessionId)}/messages`,
      {
        method: 'POST',
        body: JSON.stringify({ token, text }),
      }
    );
    return {
      message: normalizeMessage((data.message ?? data) as Record<string, unknown>, 0),
    };
  }

  async requestCall(sessionId: string, token: string, note?: string): Promise<RequestCallResponse> {
    const data = await this.request<Record<string, unknown>>(
      `/api/sessions/${encodeURIComponent(sessionId)}/request-call`,
      {
        method: 'POST',
        body: JSON.stringify({ token, note }),
      }
    );
    return {
      callRequestState: (data.callRequestState as CallRequestState) ?? 'PENDING',
    };
  }
}

interface DemoSessionRecord {
  sessionId: string;
  sessionToken: string;
  stickerId: string;
  reason: string;
  status: string;
  callRequestState: CallRequestState;
  grantExpiresAt: number | null;
  callbackPhone: string | null;
  messages: AlertMessage[];
  replyCounter: number;
}

const DEMO_OWNER_PHONE = '+919876500001';
const DEMO_EMERGENCY_PHONE = '+919876500099';

function deriveContactMode(settings: ShareSettings): ContactMode {
  if (settings.showPhoneCall === 'DIRECT' || settings.showWhatsApp === 'DIRECT') return 'DIRECT';
  if (settings.showPhoneCall === 'ASK_FIRST' || settings.showWhatsApp === 'ASK_FIRST') return 'ASK_FIRST';
  return 'PRIVATE';
}

/**
 * Interactive local simulation client for `?demo=1`.
 * Enforces full ShareSettings gating identically to the backend API.
 */
export class DemoApiClient implements IParkPingClient {
  isDemo = true;
  private status: StickerStatus;
  private shareSettings: ShareSettings;
  private sessions = new Map<string, DemoSessionRecord>();
  private timers: ReturnType<typeof setTimeout>[] = [];

  constructor(options?: {
    contactMode?: ContactMode;
    status?: StickerStatus;
    shareSettings?: Partial<ShareSettings>;
  }) {
    this.status = options?.status ?? 'ACTIVE';
    this.shareSettings = {
      ...DEFAULT_SHARE_SETTINGS,
      ...(options?.contactMode ? shareSettingsFromMode(options.contactMode) : {}),
      ...(options?.shareSettings ?? {}),
    };
  }

  getDemoShareSettings(): ShareSettings {
    return { ...this.shareSettings };
  }

  setDemoConfig(config: {
    contactMode?: ContactMode;
    status?: StickerStatus;
    shareSettings?: Partial<ShareSettings>;
  }): void {
    if (config.status) this.status = config.status;
    if (config.contactMode) {
      this.shareSettings = {
        ...this.shareSettings,
        ...shareSettingsFromMode(config.contactMode),
      };
    }
    if (config.shareSettings) {
      this.shareSettings = {
        ...this.shareSettings,
        ...config.shareSettings,
      };
    }
  }

  resetDemo(): void {
    for (const t of this.timers) clearTimeout(t);
    this.timers = [];
    this.sessions.clear();
  }

  private schedule(fn: () => void, ms: number): void {
    const id = setTimeout(fn, ms);
    this.timers.push(id);
  }

  private buildDemoActions(reason: string, includeCall: boolean, includeWa: boolean): DirectActions | undefined {
    const actions: DirectActions = {};
    if (includeCall) {
      actions.telUrl = `tel:${DEMO_OWNER_PHONE}`;
    }
    if (includeWa) {
      const plateSnippet =
        this.shareSettings.showPlate === 'FULL'
          ? ' (KA 01 AB 4821)'
          : this.shareSettings.showPlate === 'MASKED'
            ? ' (KA 01 •• 4821)'
            : '';
      const text = encodeURIComponent(
        `Hi, I scanned your ParkPing sticker${plateSnippet}. Issue: ${reason || 'Parking alert'}.`
      );
      actions.whatsappUrl = `https://wa.me/919876500001?text=${text}`;
    }
    return actions.telUrl || actions.whatsappUrl ? actions : undefined;
  }

  async getSticker(stickerId: string): Promise<StickerInfo> {
    const s = this.shareSettings;
    const isActive = this.status === 'ACTIVE';

    const directActions = isActive
      ? this.buildDemoActions('Parking alert', s.showPhoneCall === 'DIRECT', s.showWhatsApp === 'DIRECT')
      : undefined;

    const plateText =
      s.showPlate === 'FULL'
        ? 'KA 01 AB 4821'
        : s.showPlate === 'MASKED'
          ? 'KA 01 •• 4821'
          : null;

    return {
      stickerId: stickerId || 'demo-city-4821',
      ownerDisplayName: s.showOwnerName ? 'Rahul Sharma' : null,
      displayName: s.showVehicleName ? 'White Honda City ZX' : null,
      plateText,
      showPlate: s.showPlate !== 'HIDDEN',
      vehicleType: 'SEDAN',
      note: s.showNote ? 'Parked near Visitor Bay B4. Happy to move right away!' : null,
      communityLabel: s.showCommunityLabel ? 'Greenview Residency • Gate 2' : null,
      status: this.status,
      contactMode: deriveContactMode(s),
      shareSettings: { ...s },
      quickReasons: [...DEFAULT_QUICK_REASONS],
      directActions,
      emergencyTelUrl: isActive && s.showEmergencyContact === 'DIRECT' ? `tel:${DEMO_EMERGENCY_PHONE}` : null,
    };
  }

  async createAlert(stickerId: string, payload: CreateAlertRequest): Promise<CreateAlertResponse> {
    if (this.status !== 'ACTIVE') {
      throw new ApiError('Alerts are currently paused for this vehicle.', 403);
    }
    if (payload.alertType === 'CALLBACK_REQUEST' && !this.shareSettings.allowCallbackRequest) {
      throw new ApiError('Callback requests are turned off for this sticker.', 403);
    }
    if (payload.alertType === 'MESSAGE' && !this.shareSettings.allowLiveChat) {
      throw new ApiError('Live chat is turned off for this sticker.', 403);
    }

    const sessionId = `demo-${Math.random().toString(36).slice(2, 9)}`;
    const sessionToken = `tok-${Math.random().toString(36).slice(2, 12)}`;
    const now = Date.now();
    const initialMessages: AlertMessage[] = [];

    if (payload.alertType === 'CALLBACK_REQUEST') {
      const noteText = payload.message ? ` — "${payload.message}"` : '';
      initialMessages.push({
        id: `m-${now}-1`,
        sender: 'SCANNER',
        text: `Callback requested (${payload.reason})${noteText}`,
        createdAt: now,
      });
      initialMessages.push({
        id: `m-${now}-2`,
        sender: 'SYSTEM',
        text: 'Ringing owner’s phone with your callback alert…',
        createdAt: now + 50,
      });
    } else if (payload.alertType === 'CALL_ACCESS_REQUEST') {
      initialMessages.push({
        id: `m-${now}-1`,
        sender: 'SYSTEM',
        text: `Call / WhatsApp access requested for "${payload.reason}".`,
        createdAt: now,
      });
    } else {
      initialMessages.push({
        id: `m-${now}-1`,
        sender: 'SCANNER',
        text: payload.message || payload.reason,
        createdAt: now,
      });
    }

    const record: DemoSessionRecord = {
      sessionId,
      sessionToken,
      stickerId,
      reason: payload.reason,
      status: 'OPEN',
      callRequestState: payload.alertType === 'CALL_ACCESS_REQUEST' ? 'PENDING' : 'NONE',
      grantExpiresAt: null,
      callbackPhone: payload.callbackPhone ?? null,
      messages: initialMessages,
      replyCounter: 0,
    };

    this.sessions.set(sessionId, record);

    if (payload.alertType === 'CALLBACK_REQUEST') {
      this.schedule(() => {
        if (!this.sessions.has(sessionId)) return;
        record.messages.push({
          id: `m-${Date.now()}-reply`,
          sender: 'OWNER',
          text: 'Got your callback alert! Calling you right back — coming down in 2 minutes.',
          createdAt: Date.now(),
        });
      }, 2600);
    } else if (payload.alertType === 'CALL_ACCESS_REQUEST') {
      this.schedule(() => {
        if (!this.sessions.has(sessionId)) return;
        record.callRequestState = 'APPROVED';
        record.grantExpiresAt = Date.now() + 15 * 60 * 1000;
        record.messages.push({
          id: `m-${Date.now()}-approved`,
          sender: 'SYSTEM',
          text: 'Owner approved requested access for 15 minutes.',
          createdAt: Date.now(),
        });
      }, 3200);
    } else {
      this.schedule(() => {
        if (!this.sessions.has(sessionId)) return;
        record.messages.push({
          id: `m-${Date.now()}-reply`,
          sender: 'OWNER',
          text: 'Thanks for letting me know! Coming down in 2 minutes.',
          createdAt: Date.now(),
        });
      }, 2200);
    }

    return {
      sessionId,
      sessionToken,
      status: record.status,
      callRequestState: record.callRequestState,
      messages: [...record.messages],
    };
  }

  async getSession(sessionId: string, token: string): Promise<SessionState> {
    const record = this.sessions.get(sessionId);
    if (!record || record.sessionToken !== token) {
      throw new ApiError('Demo session expired. Please send a new alert.', 404);
    }

    const approvedActive =
      record.callRequestState === 'APPROVED' &&
      record.grantExpiresAt !== null &&
      record.grantExpiresAt > Date.now();

    const approvedActions = approvedActive
      ? this.buildDemoActions(
          record.reason,
          this.shareSettings.showPhoneCall !== 'HIDDEN',
          this.shareSettings.showWhatsApp !== 'HIDDEN'
        )
      : undefined;

    return {
      sessionId: record.sessionId,
      stickerId: record.stickerId,
      reason: record.reason,
      status: record.status,
      callRequestState: record.callRequestState,
      grantExpiresAt: record.grantExpiresAt,
      callbackPhone: record.callbackPhone,
      approvedActions,
      messages: [...record.messages],
    };
  }

  async sendMessage(sessionId: string, token: string, text: string): Promise<SendMessageResponse> {
    if (!this.shareSettings.allowLiveChat) {
      throw new ApiError('Live chat is turned off for this sticker.', 403);
    }
    const record = this.sessions.get(sessionId);
    if (!record || record.sessionToken !== token) {
      throw new ApiError('Demo session expired.', 404);
    }

    const msg: AlertMessage = {
      id: `m-${Date.now()}-${Math.random().toString(36).slice(2, 6)}`,
      sender: 'SCANNER',
      text,
      createdAt: Date.now(),
    };
    record.messages.push(msg);

    const replies = [
      'On my way down now — just taking the lift!',
      'I see you by Gate 2, should be there in 60 seconds.',
      'Thank you for your patience! Really appreciate the heads-up.',
    ];
    const replyText = replies[record.replyCounter % replies.length];
    record.replyCounter += 1;

    this.schedule(() => {
      if (!this.sessions.has(sessionId)) return;
      record.messages.push({
        id: `m-${Date.now()}-owner`,
        sender: 'OWNER',
        text: replyText,
        createdAt: Date.now(),
      });
    }, 2200);

    return { message: msg };
  }

  async requestCall(sessionId: string, token: string, _note?: string): Promise<RequestCallResponse> {
    const record = this.sessions.get(sessionId);
    if (!record || record.sessionToken !== token) {
      throw new ApiError('Demo session expired.', 404);
    }

    record.callRequestState = 'PENDING';
    record.messages.push({
      id: `m-${Date.now()}-req`,
      sender: 'SYSTEM',
      text: 'Requested temporary Call / WhatsApp access from the owner…',
      createdAt: Date.now(),
    });

    this.schedule(() => {
      if (!this.sessions.has(sessionId)) return;
      record.callRequestState = 'APPROVED';
      record.grantExpiresAt = Date.now() + 15 * 60 * 1000;
      record.messages.push({
        id: `m-${Date.now()}-ok`,
        sender: 'SYSTEM',
        text: 'Owner approved requested access for 15 minutes.',
        createdAt: Date.now(),
      });
    }, 3200);

    return { callRequestState: 'PENDING' };
  }
}
