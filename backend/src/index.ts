import { sendFcmAlert } from './fcm.js';
import {
  buildContactActions,
  buildTelUrl,
  formatPlateByVisibility,
  generateId,
  generateRecoveryCode,
  generateToken,
  normalizeIndianPhone,
  normalizePlate,
  sha256Hex,
  timingSafeEqualHex,
} from './phoneUtils.js';
import {
  ALERT_TYPES,
  CONTACT_MODES,
  DEFAULT_SHARE_SETTINGS,
  QUICK_REASONS,
  STICKER_STATUSES,
  VEHICLE_TYPES,
  channelVisibilityFromContactMode,
  computeUrgency,
  deriveContactMode,
  resolveShareSettings,
  sanitizeShareSettings,
  type AlertType,
  type ContactMode,
  type Env,
  type MessageRow,
  type OwnerRow,
  type PublicMessage,
  type RateLimitRow,
  type SessionRow,
  type ShareSettings,
  type StickerRow,
  type StickerStatus,
  type VehicleType,
} from './types.js';

export const MAX_BODY_BYTES = 16 * 1024;
export const ALERT_RATE_LIMIT = { windowMs: 10 * 60 * 1000, max: 5 } as const;
export const MESSAGE_RATE_LIMIT = { windowMs: 10 * 60 * 1000, max: 30 } as const;
export const REGISTER_RATE_LIMIT = { windowMs: 60 * 60 * 1000, max: 10 } as const;
export const DEFAULT_CALL_GRANT_MINUTES = 15;
export const MIN_CALL_GRANT_MINUTES = 1;
export const MAX_CALL_GRANT_MINUTES = 240;

const ALLOWED_METHODS = 'GET, POST, PUT, PATCH, DELETE, OPTIONS';
const ALLOWED_HEADERS = 'Content-Type, Authorization, X-Session-Token';

export interface RateLimitEvaluation {
  allowed: boolean;
  nextWindowStart: number;
  nextCount: number;
  retryAfterSeconds: number;
}

/**
 * Pure fixed-window rate-limit math (exported for deterministic unit testing).
 */
export function evaluateRateLimitWindow(
  existing: Pick<RateLimitRow, 'window_start' | 'count'> | null,
  nowMs: number,
  windowMs: number,
  maxRequests: number
): RateLimitEvaluation {
  if (!existing || nowMs - existing.window_start >= windowMs) {
    return {
      allowed: true,
      nextWindowStart: nowMs,
      nextCount: 1,
      retryAfterSeconds: 0,
    };
  }

  if (existing.count >= maxRequests) {
    const remainingMs = Math.max(0, windowMs - (nowMs - existing.window_start));
    return {
      allowed: false,
      nextWindowStart: existing.window_start,
      nextCount: existing.count,
      retryAfterSeconds: Math.max(1, Math.ceil(remainingMs / 1000)),
    };
  }

  return {
    allowed: true,
    nextWindowStart: existing.window_start,
    nextCount: existing.count + 1,
    retryAfterSeconds: 0,
  };
}

function buildCorsHeaders(request: Request, env: Env): Headers {
  const headers = new Headers();
  const rawAllowed = (env.ALLOWED_ORIGINS ?? '*').trim();
  const origin = request.headers.get('Origin');

  if (rawAllowed === '*' || !rawAllowed) {
    headers.set('Access-Control-Allow-Origin', '*');
  } else {
    const allowList = rawAllowed
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);
    if (origin && allowList.includes(origin)) {
      headers.set('Access-Control-Allow-Origin', origin);
      headers.set('Vary', 'Origin');
    }
  }

  headers.set('Access-Control-Allow-Methods', ALLOWED_METHODS);
  headers.set('Access-Control-Allow-Headers', ALLOWED_HEADERS);
  headers.set('Access-Control-Max-Age', '86400');
  headers.set('X-Content-Type-Options', 'nosniff');
  headers.set('Referrer-Policy', 'strict-origin-when-cross-origin');
  headers.set('Cache-Control', 'no-store');
  return headers;
}

function jsonResponse(
  request: Request,
  env: Env,
  data: unknown,
  status = 200,
  extraHeaders?: Record<string, string>
): Response {
  const headers = buildCorsHeaders(request, env);
  headers.set('Content-Type', 'application/json; charset=utf-8');
  if (extraHeaders) {
    for (const [key, value] of Object.entries(extraHeaders)) {
      headers.set(key, value);
    }
  }
  return new Response(JSON.stringify(data), { status, headers });
}

function errorResponse(
  request: Request,
  env: Env,
  status: number,
  message: string,
  extraHeaders?: Record<string, string>
): Response {
  return jsonResponse(request, env, { error: message }, status, extraHeaders);
}

class PayloadError extends Error {
  constructor(public readonly status: number, message: string) {
    super(message);
  }
}

async function readJsonBody(request: Request): Promise<Record<string, unknown>> {
  const contentLengthHeader = request.headers.get('Content-Length');
  if (contentLengthHeader) {
    const declared = Number(contentLengthHeader);
    if (Number.isFinite(declared) && declared > MAX_BODY_BYTES) {
      throw new PayloadError(413, 'Request payload too large');
    }
  }

  const rawText = await request.text();
  const actualBytes = new TextEncoder().encode(rawText).byteLength;
  if (actualBytes > MAX_BODY_BYTES) {
    throw new PayloadError(413, 'Request payload too large');
  }
  if (!rawText.trim()) {
    return {};
  }

  try {
    const parsed: unknown = JSON.parse(rawText);
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      throw new PayloadError(400, 'Request body must be a JSON object');
    }
    return parsed as Record<string, unknown>;
  } catch (err) {
    if (err instanceof PayloadError) throw err;
    throw new PayloadError(400, 'Invalid JSON body');
  }
}

function cleanString(value: unknown, maxLen: number): string {
  if (typeof value !== 'string') return '';
  return value.trim().slice(0, maxLen);
}

function isOneOf<T extends readonly string[]>(list: T, value: unknown): value is T[number] {
  return typeof value === 'string' && list.includes(value);
}

function getClientIp(request: Request): string {
  const cfIp = request.headers.get('CF-Connecting-IP');
  if (cfIp?.trim()) return cfIp.trim();
  const xff = request.headers.get('X-Forwarded-For');
  if (xff?.trim()) return xff.split(',')[0].trim();
  return 'unknown';
}

function mapMessageRow(row: MessageRow): PublicMessage {
  return {
    id: row.id,
    sender: row.sender,
    text: row.text,
    createdAt: row.created_at,
  };
}

function mapOwnerSticker(row: StickerRow) {
  const shareSettings = resolveShareSettings(row);
  return {
    stickerId: row.id,
    displayName: row.display_name,
    ownerDisplayName: row.owner_display_name || undefined,
    plateText: row.plate_text,
    showPlate: shareSettings.showPlate === 'FULL',
    vehicleType: row.vehicle_type,
    note: row.note,
    communityLabel: row.community_label,
    phoneE164: row.phone_e164,
    whatsappE164: row.whatsapp_e164,
    emergencyPhoneE164: row.emergency_phone_e164 || undefined,
    contactMode: row.contact_mode,
    shareSettings,
    status: row.status,
    createdAt: row.created_at,
    updatedAt: row.updated_at,
  };
}

function hasAnyCallableChannel(shareSettings: ShareSettings): boolean {
  return shareSettings.showPhoneCall !== 'HIDDEN' || shareSettings.showWhatsApp !== 'HIDDEN';
}

function isGrantCurrentlyActive(
  session: SessionRow,
  sticker: StickerRow,
  shareSettings: ShareSettings,
  nowMs: number
): boolean {
  return (
    session.call_request_state === 'APPROVED' &&
    session.grant_expires_at !== null &&
    session.grant_expires_at > nowMs &&
    sticker.status === 'ACTIVE' &&
    hasAnyCallableChannel(shareSettings)
  );
}

async function checkRateLimit(
  env: Env,
  ctx: ExecutionContext,
  scope: string,
  identifier: string,
  windowMs: number,
  maxRequests: number,
  nowMs: number
): Promise<RateLimitEvaluation> {
  const bucketKey = await sha256Hex(`${scope}:${identifier}`);
  const existing = await env.DB.prepare(
    'SELECT bucket_key, window_start, count, updated_at FROM rate_limits WHERE bucket_key = ?'
  )
    .bind(bucketKey)
    .first<RateLimitRow>();

  const result = evaluateRateLimitWindow(existing ?? null, nowMs, windowMs, maxRequests);

  if (result.allowed) {
    await env.DB.prepare(
      `INSERT INTO rate_limits (bucket_key, window_start, count, updated_at)
       VALUES (?, ?, ?, ?)
       ON CONFLICT(bucket_key) DO UPDATE SET
         window_start = excluded.window_start,
         count = excluded.count,
         updated_at = excluded.updated_at`
    )
      .bind(bucketKey, result.nextWindowStart, result.nextCount, nowMs)
      .run();

    // Opportunistically prune stale windows (~5% of allowed requests) to keep D1 tiny.
    if (Math.random() < 0.05) {
      const cutoff = nowMs - 2 * 60 * 60 * 1000;
      ctx.waitUntil(
        env.DB.prepare('DELETE FROM rate_limits WHERE window_start < ?').bind(cutoff).run()
      );
    }
  }

  return result;
}

async function authenticateOwner(request: Request, env: Env): Promise<OwnerRow | null> {
  const authHeader = request.headers.get('Authorization') ?? '';
  const match = authHeader.match(/^Bearer\s+(.+)$/i);
  if (!match) return null;
  const rawToken = match[1].trim();
  if (!rawToken || rawToken.length > 256) return null;

  const tokenHash = await sha256Hex(rawToken);
  const owner = await env.DB.prepare(
    `SELECT id, display_name, token_hash, recovery_code_hash, fcm_token, created_at, updated_at
     FROM owners WHERE token_hash = ?`
  )
    .bind(tokenHash)
    .first<OwnerRow>();

  if (!owner || !timingSafeEqualHex(owner.token_hash, tokenHash)) {
    return null;
  }
  return owner;
}

async function verifySessionToken(
  session: SessionRow,
  rawToken: string
): Promise<boolean> {
  if (!rawToken || rawToken.length > 256) return false;
  const candidateHash = await sha256Hex(rawToken);
  return timingSafeEqualHex(session.token_hash, candidateHash);
}

async function getSessionMessages(env: Env, sessionId: string): Promise<PublicMessage[]> {
  const rows = await env.DB.prepare(
    'SELECT id, session_id, sender, text, created_at FROM messages WHERE session_id = ? ORDER BY created_at ASC'
  )
    .bind(sessionId)
    .all<MessageRow>();
  return (rows.results ?? []).map(mapMessageRow);
}

async function getStickerById(env: Env, stickerId: string): Promise<StickerRow | null> {
  const row = await env.DB.prepare(
    `SELECT id, owner_id, display_name, plate_text, show_plate, vehicle_type,
            note, community_label, phone_e164, whatsapp_e164, emergency_phone_e164,
            owner_display_name, contact_mode, share_settings_json, status,
            created_at, updated_at
     FROM stickers WHERE id = ?`
  )
    .bind(stickerId)
    .first<StickerRow>();
  return row ?? null;
}

async function getOwnerPublicName(env: Env, ownerId: string): Promise<string> {
  const row = await env.DB.prepare('SELECT display_name FROM owners WHERE id = ?')
    .bind(ownerId)
    .first<{ display_name: string }>();
  return row?.display_name ?? '';
}

async function getSessionById(env: Env, sessionId: string): Promise<SessionRow | null> {
  const row = await env.DB.prepare(
    `SELECT id, sticker_id, owner_id, token_hash, alert_type, reason, urgency,
            scanner_name, callback_phone, status, call_request_state,
            grant_expires_at, created_at, updated_at
     FROM sessions WHERE id = ?`
  )
    .bind(sessionId)
    .first<SessionRow>();
  return row ?? null;
}

function safeDecodeSegment(segment: string): string | null {
  try {
    return decodeURIComponent(segment);
  } catch {
    return null;
  }
}

export async function handleRequest(
  request: Request,
  env: Env,
  ctx: ExecutionContext
): Promise<Response> {
  if (request.method === 'OPTIONS') {
    return new Response(null, { status: 204, headers: buildCorsHeaders(request, env) });
  }

  const url = new URL(request.url);
  const path = url.pathname.replace(/\/+$/, '') || '/';
  const method = request.method.toUpperCase();
  const nowMs = Date.now();

  try {
    // ── Health check ──────────────────────────────────────────────────────────
    if (method === 'GET' && path === '/api/health') {
      return jsonResponse(request, env, { ok: true, service: 'parkping-api', time: nowMs });
    }

    // ── Public: GET /api/stickers/:stickerId ──────────────────────────────────
    const stickerMatch = path.match(/^\/api\/stickers\/([^/]+)$/);
    if (method === 'GET' && stickerMatch) {
      const stickerId = safeDecodeSegment(stickerMatch[1]);
      if (!stickerId) return errorResponse(request, env, 400, 'Invalid stickerId');

      const sticker = await getStickerById(env, stickerId);
      if (!sticker) return errorResponse(request, env, 404, 'Sticker not found');

      const shareSettings = resolveShareSettings(sticker);
      const displayPlate = formatPlateByVisibility(sticker.plate_text, shareSettings.showPlate);

      // STRICT PRIVACY GATE: omit every field disabled in shareSettings, and NEVER
      // expose phone/WhatsApp/emergency URLs unless ACTIVE and set to DIRECT.
      const payload: Record<string, unknown> = {
        stickerId: sticker.id,
        showPlate: shareSettings.showPlate === 'FULL',
        vehicleType: sticker.vehicle_type,
        status: sticker.status,
        contactMode: deriveContactMode(shareSettings),
        shareSettings,
        quickReasons: [...QUICK_REASONS],
      };

      if (shareSettings.showOwnerName) {
        const resolvedOwnerName =
          sticker.owner_display_name || (await getOwnerPublicName(env, sticker.owner_id));
        if (resolvedOwnerName) {
          payload.ownerDisplayName = resolvedOwnerName;
        }
      }

      if (shareSettings.showVehicleName) {
        payload.displayName = sticker.display_name;
      }

      if (shareSettings.showPlate !== 'HIDDEN' && displayPlate) {
        payload.plateText = displayPlate;
      }

      if (shareSettings.showNote && sticker.note) {
        payload.note = sticker.note;
      }

      if (shareSettings.showCommunityLabel && sticker.community_label) {
        payload.communityLabel = sticker.community_label;
      }

      if (sticker.status === 'ACTIVE') {
        const directActions = buildContactActions(
          sticker.phone_e164,
          sticker.whatsapp_e164,
          {
            vehicleName: shareSettings.showVehicleName ? sticker.display_name : undefined,
            plateText: shareSettings.showPlate !== 'HIDDEN' ? displayPlate : undefined,
          },
          {
            includePhone: shareSettings.showPhoneCall === 'DIRECT',
            includeWhatsApp: shareSettings.showWhatsApp === 'DIRECT',
          }
        );
        if (directActions) {
          payload.directActions = directActions;
        }

        if (
          shareSettings.showEmergencyContact === 'DIRECT' &&
          sticker.emergency_phone_e164
        ) {
          const emergencyTelUrl = buildTelUrl(sticker.emergency_phone_e164);
          if (emergencyTelUrl) {
            payload.emergencyTelUrl = emergencyTelUrl;
          }
        }
      }

      return jsonResponse(request, env, payload);
    }

    // ── Public: POST /api/stickers/:stickerId/alerts ──────────────────────────
    const alertMatch = path.match(/^\/api\/stickers\/([^/]+)\/alerts$/);
    if (method === 'POST' && alertMatch) {
      const stickerId = safeDecodeSegment(alertMatch[1]);
      if (!stickerId) return errorResponse(request, env, 400, 'Invalid stickerId');

      const body = await readJsonBody(request);

      // Honeypot check: silently pretend success without persisting or pushing.
      if (typeof body.website === 'string' && body.website.trim().length > 0) {
        const fakeSessionId = generateId('ses', 9);
        const fakeToken = generateToken(24);
        return jsonResponse(
          request,
          env,
          {
            sessionId: fakeSessionId,
            sessionToken: fakeToken,
            status: 'OPEN',
            callRequestState: 'NONE',
            messages: [
              {
                id: generateId('msg', 9),
                sender: 'SCANNER',
                text: cleanString(body.message, 500) || 'Alert sent.',
                createdAt: nowMs,
              },
            ],
          },
          201
        );
      }

      const sticker = await getStickerById(env, stickerId);
      if (!sticker) return errorResponse(request, env, 404, 'Sticker not found');
      if (sticker.status !== 'ACTIVE') {
        return errorResponse(
          request,
          env,
          403,
          sticker.status === 'PAUSED'
            ? 'This sticker is currently paused by the owner'
            : 'This sticker has been revoked'
        );
      }

      const shareSettings = resolveShareSettings(sticker);
      const alertType: AlertType = isOneOf(ALERT_TYPES, body.alertType)
        ? body.alertType
        : 'MESSAGE';

      if (alertType === 'CALLBACK_REQUEST' && !shareSettings.allowCallbackRequest) {
        return errorResponse(
          request,
          env,
          403,
          'Callback requests are disabled by the vehicle owner'
        );
      }
      if (alertType === 'MESSAGE' && !shareSettings.allowLiveChat) {
        return errorResponse(request, env, 403, 'Live chat is disabled by the vehicle owner');
      }
      if (alertType === 'CALL_ACCESS_REQUEST' && !hasAnyCallableChannel(shareSettings)) {
        return errorResponse(
          request,
          env,
          403,
          'Call and WhatsApp access requests are disabled for this sticker'
        );
      }

      const clientIp = getClientIp(request);
      const rl = await checkRateLimit(
        env,
        ctx,
        'alert',
        `${clientIp}:${stickerId}`,
        ALERT_RATE_LIMIT.windowMs,
        ALERT_RATE_LIMIT.max,
        nowMs
      );
      if (!rl.allowed) {
        return errorResponse(
          request,
          env,
          429,
          'Too many alerts sent for this vehicle. Please wait a few minutes.',
          { 'Retry-After': String(rl.retryAfterSeconds) }
        );
      }

      const reason = cleanString(body.reason, 60) || 'Other';
      const rawMessage = cleanString(body.message, 1000);
      const scannerName = cleanString(body.scannerName, 80);
      const rawCallbackPhone = cleanString(body.callbackPhone, 32);

      let callbackPhone = '';
      if (rawCallbackPhone) {
        const normalized = normalizeIndianPhone(rawCallbackPhone);
        if (!normalized) {
          return errorResponse(request, env, 400, 'Please enter a valid 10-digit Indian mobile number');
        }
        callbackPhone = normalized;
      } else if (alertType === 'CALLBACK_REQUEST') {
        return errorResponse(request, env, 400, 'callbackPhone is required for CALLBACK_REQUEST');
      }

      let messageText = rawMessage;
      if (!messageText) {
        if (alertType === 'CALLBACK_REQUEST') {
          messageText = `Requested a callback on ${callbackPhone} (${reason}).`;
        } else if (alertType === 'CALL_ACCESS_REQUEST') {
          messageText = `Requested call / WhatsApp access (${reason}).`;
        } else {
          return errorResponse(request, env, 400, 'Message text is required');
        }
      }

      const urgency = computeUrgency(reason);
      const callRequestState = alertType === 'CALL_ACCESS_REQUEST' ? 'PENDING' : 'NONE';
      const sessionId = generateId('ses', 10);
      const sessionToken = generateToken(32);
      const tokenHash = await sha256Hex(sessionToken);
      const messageId = generateId('msg', 10);

      await env.DB.batch([
        env.DB.prepare(
          `INSERT INTO sessions (
             id, sticker_id, owner_id, token_hash, alert_type, reason, urgency,
             scanner_name, callback_phone, status, call_request_state,
             grant_expires_at, created_at, updated_at
           ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'OPEN', ?, NULL, ?, ?)`
        ).bind(
          sessionId,
          sticker.id,
          sticker.owner_id,
          tokenHash,
          alertType,
          reason,
          urgency,
          scannerName,
          callbackPhone,
          callRequestState,
          nowMs,
          nowMs
        ),
        env.DB.prepare(
          `INSERT INTO messages (id, session_id, sender, text, created_at)
           VALUES (?, ?, 'SCANNER', ?, ?)`
        ).bind(messageId, sessionId, messageText, nowMs),
      ]);

      const owner = await env.DB.prepare('SELECT fcm_token FROM owners WHERE id = ?')
        .bind(sticker.owner_id)
        .first<{ fcm_token: string | null }>();

      const fcmPlate = formatPlateByVisibility(sticker.plate_text, shareSettings.showPlate);
      ctx.waitUntil(
        sendFcmAlert(env, owner?.fcm_token, {
          alertType,
          urgency,
          stickerId: sticker.id,
          sessionId,
          vehicleName: sticker.display_name,
          plateText: fcmPlate || sticker.plate_text,
          reason,
          messagePreview: messageText.slice(0, 180),
          callbackPhone,
          scannerName,
        })
      );

      const initialMessage: PublicMessage = {
        id: messageId,
        sender: 'SCANNER',
        text: messageText,
        createdAt: nowMs,
      };

      return jsonResponse(
        request,
        env,
        {
          sessionId,
          sessionToken,
          status: 'OPEN',
          callRequestState,
          messages: [initialMessage],
        },
        201
      );
    }

    // ── Public: GET /api/sessions/:sessionId?token=... ────────────────────────
    const sessionMatch = path.match(/^\/api\/sessions\/([^/]+)$/);
    if (method === 'GET' && sessionMatch) {
      const sessionId = safeDecodeSegment(sessionMatch[1]);
      if (!sessionId) return errorResponse(request, env, 400, 'Invalid sessionId');

      const token =
        url.searchParams.get('token')?.trim() ||
        request.headers.get('X-Session-Token')?.trim() ||
        '';
      if (!token) return errorResponse(request, env, 401, 'Session token required');

      const session = await getSessionById(env, sessionId);
      if (!session) return errorResponse(request, env, 404, 'Session not found');
      if (!(await verifySessionToken(session, token))) {
        return errorResponse(request, env, 401, 'Invalid session token');
      }

      const sticker = await getStickerById(env, session.sticker_id);
      if (!sticker) return errorResponse(request, env, 404, 'Sticker not found');

      const shareSettings = resolveShareSettings(sticker);
      const messages = await getSessionMessages(env, session.id);

      // STRICT PRIVACY GATE: approvedActions returned ONLY when APPROVED, unexpired,
      // sticker is ACTIVE, and ONLY for channels not set to "HIDDEN".
      const displayPlate = formatPlateByVisibility(sticker.plate_text, shareSettings.showPlate);
      const approvedActions = isGrantCurrentlyActive(session, sticker, shareSettings, nowMs)
        ? buildContactActions(
            sticker.phone_e164,
            sticker.whatsapp_e164,
            {
              vehicleName: shareSettings.showVehicleName ? sticker.display_name : undefined,
              plateText: shareSettings.showPlate !== 'HIDDEN' ? displayPlate : undefined,
              reason: session.reason,
            },
            {
              includePhone: shareSettings.showPhoneCall !== 'HIDDEN',
              includeWhatsApp: shareSettings.showWhatsApp !== 'HIDDEN',
            }
          )
        : undefined;

      const payload: Record<string, unknown> = {
        sessionId: session.id,
        stickerId: session.sticker_id,
        reason: session.reason,
        status: session.status,
        callRequestState: session.call_request_state,
        messages,
      };
      if (session.grant_expires_at !== null) {
        payload.grantExpiresAt = session.grant_expires_at;
      }
      if (session.callback_phone) {
        payload.callbackPhone = session.callback_phone;
      }
      if (approvedActions) {
        payload.approvedActions = approvedActions;
      }

      return jsonResponse(request, env, payload);
    }

    // ── Public: POST /api/sessions/:sessionId/messages ────────────────────────
    const sessionMsgMatch = path.match(/^\/api\/sessions\/([^/]+)\/messages$/);
    if (method === 'POST' && sessionMsgMatch) {
      const sessionId = safeDecodeSegment(sessionMsgMatch[1]);
      if (!sessionId) return errorResponse(request, env, 400, 'Invalid sessionId');

      const body = await readJsonBody(request);
      const token =
        cleanString(body.token, 256) || request.headers.get('X-Session-Token')?.trim() || '';
      if (!token) return errorResponse(request, env, 401, 'Session token required');

      const text = cleanString(body.text, 1000);
      if (!text) return errorResponse(request, env, 400, 'Message text is required');

      const session = await getSessionById(env, sessionId);
      if (!session) return errorResponse(request, env, 404, 'Session not found');
      if (!(await verifySessionToken(session, token))) {
        return errorResponse(request, env, 401, 'Invalid session token');
      }
      if (session.status !== 'OPEN') {
        return errorResponse(request, env, 403, 'This conversation is closed or blocked');
      }

      const sticker = await getStickerById(env, session.sticker_id);
      if (!sticker || sticker.status !== 'ACTIVE') {
        return errorResponse(request, env, 403, 'This sticker is no longer active');
      }

      const shareSettings = resolveShareSettings(sticker);
      if (!shareSettings.allowLiveChat) {
        return errorResponse(request, env, 403, 'Live chat is disabled by the vehicle owner');
      }

      const clientIp = getClientIp(request);
      const rl = await checkRateLimit(
        env,
        ctx,
        'msg',
        `${clientIp}:${sessionId}`,
        MESSAGE_RATE_LIMIT.windowMs,
        MESSAGE_RATE_LIMIT.max,
        nowMs
      );
      if (!rl.allowed) {
        return errorResponse(request, env, 429, 'Sending messages too fast. Please slow down.', {
          'Retry-After': String(rl.retryAfterSeconds),
        });
      }

      const messageId = generateId('msg', 10);
      await env.DB.batch([
        env.DB.prepare(
          `INSERT INTO messages (id, session_id, sender, text, created_at)
           VALUES (?, ?, 'SCANNER', ?, ?)`
        ).bind(messageId, session.id, text, nowMs),
        env.DB.prepare('UPDATE sessions SET updated_at = ? WHERE id = ?').bind(nowMs, session.id),
      ]);

      const owner = await env.DB.prepare('SELECT fcm_token FROM owners WHERE id = ?')
        .bind(session.owner_id)
        .first<{ fcm_token: string | null }>();

      const fcmPlate = formatPlateByVisibility(sticker.plate_text, shareSettings.showPlate);
      ctx.waitUntil(
        sendFcmAlert(env, owner?.fcm_token, {
          alertType: 'MESSAGE',
          urgency: session.urgency,
          stickerId: sticker.id,
          sessionId: session.id,
          vehicleName: sticker.display_name,
          plateText: fcmPlate || sticker.plate_text,
          reason: session.reason,
          messagePreview: text.slice(0, 180),
          callbackPhone: session.callback_phone,
          scannerName: session.scanner_name,
        })
      );

      const message: PublicMessage = {
        id: messageId,
        sender: 'SCANNER',
        text,
        createdAt: nowMs,
      };
      return jsonResponse(request, env, { message }, 201);
    }

    // ── Public: POST /api/sessions/:sessionId/request-call ────────────────────
    const requestCallMatch = path.match(/^\/api\/sessions\/([^/]+)\/request-call$/);
    if (method === 'POST' && requestCallMatch) {
      const sessionId = safeDecodeSegment(requestCallMatch[1]);
      if (!sessionId) return errorResponse(request, env, 400, 'Invalid sessionId');

      const body = await readJsonBody(request);
      const token =
        cleanString(body.token, 256) || request.headers.get('X-Session-Token')?.trim() || '';
      if (!token) return errorResponse(request, env, 401, 'Session token required');

      const session = await getSessionById(env, sessionId);
      if (!session) return errorResponse(request, env, 404, 'Session not found');
      if (!(await verifySessionToken(session, token))) {
        return errorResponse(request, env, 401, 'Invalid session token');
      }
      if (session.status !== 'OPEN') {
        return errorResponse(request, env, 403, 'This conversation is closed or blocked');
      }

      const sticker = await getStickerById(env, session.sticker_id);
      if (!sticker || sticker.status !== 'ACTIVE') {
        return errorResponse(request, env, 403, 'This sticker is no longer active');
      }

      const shareSettings = resolveShareSettings(sticker);
      if (!hasAnyCallableChannel(shareSettings)) {
        return errorResponse(
          request,
          env,
          403,
          'Call and WhatsApp access requests are disabled for this sticker'
        );
      }

      const note = cleanString(body.note, 300);
      const messageText = note
        ? `Requested call / WhatsApp access: ${note}`
        : 'Requested call / WhatsApp access.';
      const messageId = generateId('msg', 10);

      await env.DB.batch([
        env.DB.prepare(
          `UPDATE sessions
           SET call_request_state = 'PENDING', grant_expires_at = NULL, updated_at = ?
           WHERE id = ?`
        ).bind(nowMs, session.id),
        env.DB.prepare(
          `INSERT INTO messages (id, session_id, sender, text, created_at)
           VALUES (?, ?, ?, ?, ?)`
        ).bind(messageId, session.id, note ? 'SCANNER' : 'SYSTEM', messageText, nowMs),
      ]);

      const owner = await env.DB.prepare('SELECT fcm_token FROM owners WHERE id = ?')
        .bind(session.owner_id)
        .first<{ fcm_token: string | null }>();

      const fcmPlate = formatPlateByVisibility(sticker.plate_text, shareSettings.showPlate);
      ctx.waitUntil(
        sendFcmAlert(env, owner?.fcm_token, {
          alertType: 'CALL_ACCESS_REQUEST',
          urgency: 'URGENT',
          stickerId: sticker.id,
          sessionId: session.id,
          vehicleName: sticker.display_name,
          plateText: fcmPlate || sticker.plate_text,
          reason: session.reason,
          messagePreview: messageText.slice(0, 180),
          callbackPhone: session.callback_phone,
          scannerName: session.scanner_name,
        })
      );

      return jsonResponse(request, env, { callRequestState: 'PENDING' }, 200);
    }

    // ── Owner: POST /api/owners/register ──────────────────────────────────────
    if (method === 'POST' && path === '/api/owners/register') {
      const clientIp = getClientIp(request);
      const rl = await checkRateLimit(
        env,
        ctx,
        'reg',
        clientIp,
        REGISTER_RATE_LIMIT.windowMs,
        REGISTER_RATE_LIMIT.max,
        nowMs
      );
      if (!rl.allowed) {
        return errorResponse(request, env, 429, 'Too many registrations. Please try again later.', {
          'Retry-After': String(rl.retryAfterSeconds),
        });
      }

      const body = await readJsonBody(request);
      const displayName = cleanString(body.displayName, 80);
      if (!displayName) {
        return errorResponse(request, env, 400, 'displayName is required');
      }
      const fcmToken = cleanString(body.fcmToken, 4096) || null;

      const ownerId = generateId('own', 10);
      const ownerToken = generateToken(32);
      const recoveryCode = generateRecoveryCode();
      const [tokenHash, recoveryCodeHash] = await Promise.all([
        sha256Hex(ownerToken),
        sha256Hex(recoveryCode),
      ]);

      await env.DB.prepare(
        `INSERT INTO owners (id, display_name, token_hash, recovery_code_hash, fcm_token, created_at, updated_at)
         VALUES (?, ?, ?, ?, ?, ?, ?)`
      )
        .bind(ownerId, displayName, tokenHash, recoveryCodeHash, fcmToken, nowMs, nowMs)
        .run();

      return jsonResponse(request, env, { ownerId, ownerToken, recoveryCode }, 201);
    }

    // ── Authenticated Owner Routes ────────────────────────────────────────────
    if (path.startsWith('/api/owner/') || path === '/api/owners/fcm-token') {
      const owner = await authenticateOwner(request, env);
      if (!owner) {
        return errorResponse(request, env, 401, 'Valid owner Bearer token required');
      }

      // PUT /api/owners/fcm-token
      if (method === 'PUT' && path === '/api/owners/fcm-token') {
        const body = await readJsonBody(request);
        const fcmToken = cleanString(body.fcmToken, 4096);
        if (!fcmToken) {
          return errorResponse(request, env, 400, 'fcmToken is required');
        }
        await env.DB.prepare('UPDATE owners SET fcm_token = ?, updated_at = ? WHERE id = ?')
          .bind(fcmToken, nowMs, owner.id)
          .run();
        return jsonResponse(request, env, { ok: true });
      }

      // GET /api/owner/stickers
      if (method === 'GET' && path === '/api/owner/stickers') {
        const rows = await env.DB.prepare(
          `SELECT id, owner_id, display_name, plate_text, show_plate, vehicle_type,
                  note, community_label, phone_e164, whatsapp_e164, emergency_phone_e164,
                  owner_display_name, contact_mode, share_settings_json, status,
                  created_at, updated_at
           FROM stickers WHERE owner_id = ? ORDER BY created_at DESC`
        )
          .bind(owner.id)
          .all<StickerRow>();
        return jsonResponse(request, env, {
          stickers: (rows.results ?? []).map(mapOwnerSticker),
        });
      }

      // POST /api/owner/stickers
      if (method === 'POST' && path === '/api/owner/stickers') {
        const body = await readJsonBody(request);
        const displayName = cleanString(body.displayName, 80);
        if (!displayName) {
          return errorResponse(request, env, 400, 'displayName is required');
        }

        const customId = cleanString(body.stickerId, 32);
        if (customId && !/^[a-zA-Z0-9_-]{4,32}$/.test(customId)) {
          return errorResponse(
            request,
            env,
            400,
            'stickerId must be 4-32 characters (letters, numbers, -, _)'
          );
        }
        const stickerId = customId || generateId('pk', 6);

        const plateText = normalizePlate(cleanString(body.plateText, 24));
        const ownerDisplayName = cleanString(body.ownerDisplayName, 80);
        const vehicleType: VehicleType = isOneOf(VEHICLE_TYPES, body.vehicleType)
          ? body.vehicleType
          : 'SEDAN';
        const note = cleanString(body.note, 300);
        const communityLabel = cleanString(body.communityLabel, 80);
        const status: StickerStatus = isOneOf(STICKER_STATUSES, body.status)
          ? body.status
          : 'ACTIVE';

        // Build shareSettings, preserving backward compatibility with legacy contactMode/showPlate.
        let baseSettings: ShareSettings = { ...DEFAULT_SHARE_SETTINGS };
        if (typeof body.showPlate === 'boolean') {
          baseSettings.showPlate = body.showPlate ? 'FULL' : 'MASKED';
        }
        if (isOneOf(CONTACT_MODES, body.contactMode)) {
          const ch = channelVisibilityFromContactMode(body.contactMode);
          baseSettings.showPhoneCall = ch;
          baseSettings.showWhatsApp = ch;
        }
        const shareSettings = sanitizeShareSettings(body.shareSettings, baseSettings);
        const contactMode: ContactMode = isOneOf(CONTACT_MODES, body.contactMode) && !body.shareSettings
          ? body.contactMode
          : deriveContactMode(shareSettings);
        const showPlate = shareSettings.showPlate === 'FULL' ? 1 : 0;

        const rawPhone = cleanString(body.phoneE164 ?? body.phone, 32);
        const rawWa = cleanString(body.whatsappE164 ?? body.whatsapp, 32);
        const rawEmergency = cleanString(body.emergencyPhoneE164 ?? body.emergencyPhone, 32);
        let phoneE164 = '';
        let whatsappE164 = '';
        let emergencyPhoneE164 = '';
        if (rawPhone) {
          const norm = normalizeIndianPhone(rawPhone);
          if (!norm) return errorResponse(request, env, 400, 'Invalid phoneE164');
          phoneE164 = norm;
        }
        if (rawWa) {
          const norm = normalizeIndianPhone(rawWa);
          if (!norm) return errorResponse(request, env, 400, 'Invalid whatsappE164');
          whatsappE164 = norm;
        } else if (phoneE164) {
          whatsappE164 = phoneE164;
        }
        if (rawEmergency) {
          const norm = normalizeIndianPhone(rawEmergency);
          if (!norm) return errorResponse(request, env, 400, 'Invalid emergencyPhoneE164');
          emergencyPhoneE164 = norm;
        }

        await env.DB.prepare(
          `INSERT INTO stickers (
             id, owner_id, display_name, plate_text, show_plate, vehicle_type,
             note, community_label, phone_e164, whatsapp_e164, emergency_phone_e164,
             owner_display_name, contact_mode, share_settings_json, status,
             created_at, updated_at
           ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
        )
          .bind(
            stickerId,
            owner.id,
            displayName,
            plateText,
            showPlate,
            vehicleType,
            note,
            communityLabel,
            phoneE164,
            whatsappE164,
            emergencyPhoneE164,
            ownerDisplayName,
            contactMode,
            JSON.stringify(shareSettings),
            status,
            nowMs,
            nowMs
          )
          .run();

        const created = await getStickerById(env, stickerId);
        return jsonResponse(request, env, { sticker: created ? mapOwnerSticker(created) : null }, 201);
      }

      // PATCH / DELETE /api/owner/stickers/:stickerId
      const ownerStickerMatch = path.match(/^\/api\/owner\/stickers\/([^/]+)$/);
      if (ownerStickerMatch) {
        const stickerId = safeDecodeSegment(ownerStickerMatch[1]);
        if (!stickerId) return errorResponse(request, env, 400, 'Invalid stickerId');

        const existing = await getStickerById(env, stickerId);
        if (!existing || existing.owner_id !== owner.id) {
          return errorResponse(request, env, 404, 'Sticker not found');
        }

        if (method === 'DELETE') {
          await env.DB.prepare('DELETE FROM stickers WHERE id = ? AND owner_id = ?')
            .bind(stickerId, owner.id)
            .run();
          return jsonResponse(request, env, { ok: true, stickerId });
        }

        if (method === 'PATCH') {
          const body = await readJsonBody(request);
          const displayName =
            body.displayName !== undefined
              ? cleanString(body.displayName, 80) || existing.display_name
              : existing.display_name;
          const ownerDisplayName =
            body.ownerDisplayName !== undefined
              ? cleanString(body.ownerDisplayName, 80)
              : existing.owner_display_name;
          const plateText =
            body.plateText !== undefined
              ? normalizePlate(cleanString(body.plateText, 24))
              : existing.plate_text;
          const vehicleType: VehicleType = isOneOf(VEHICLE_TYPES, body.vehicleType)
            ? body.vehicleType
            : existing.vehicle_type;
          const note = body.note !== undefined ? cleanString(body.note, 300) : existing.note;
          const communityLabel =
            body.communityLabel !== undefined
              ? cleanString(body.communityLabel, 80)
              : existing.community_label;
          const status: StickerStatus = isOneOf(STICKER_STATUSES, body.status)
            ? body.status
            : existing.status;

          let nextSettings = resolveShareSettings(existing);
          if (typeof body.showPlate === 'boolean') {
            nextSettings.showPlate = body.showPlate ? 'FULL' : 'MASKED';
          }
          if (isOneOf(CONTACT_MODES, body.contactMode)) {
            const ch = channelVisibilityFromContactMode(body.contactMode);
            nextSettings.showPhoneCall = ch;
            nextSettings.showWhatsApp = ch;
          }
          if (body.shareSettings !== undefined) {
            nextSettings = sanitizeShareSettings(body.shareSettings, nextSettings);
          }

          const contactMode: ContactMode =
            isOneOf(CONTACT_MODES, body.contactMode) && body.shareSettings === undefined
              ? body.contactMode
              : deriveContactMode(nextSettings);
          const showPlate = nextSettings.showPlate === 'FULL' ? 1 : 0;

          let phoneE164 = existing.phone_e164;
          if (body.phoneE164 !== undefined || body.phone !== undefined) {
            const rawPhone = cleanString(body.phoneE164 ?? body.phone, 32);
            if (!rawPhone) {
              phoneE164 = '';
            } else {
              const norm = normalizeIndianPhone(rawPhone);
              if (!norm) return errorResponse(request, env, 400, 'Invalid phoneE164');
              phoneE164 = norm;
            }
          }

          let whatsappE164 = existing.whatsapp_e164;
          if (body.whatsappE164 !== undefined || body.whatsapp !== undefined) {
            const rawWa = cleanString(body.whatsappE164 ?? body.whatsapp, 32);
            if (!rawWa) {
              whatsappE164 = '';
            } else {
              const norm = normalizeIndianPhone(rawWa);
              if (!norm) return errorResponse(request, env, 400, 'Invalid whatsappE164');
              whatsappE164 = norm;
            }
          }

          let emergencyPhoneE164 = existing.emergency_phone_e164;
          if (body.emergencyPhoneE164 !== undefined || body.emergencyPhone !== undefined) {
            const rawEmergency = cleanString(body.emergencyPhoneE164 ?? body.emergencyPhone, 32);
            if (!rawEmergency) {
              emergencyPhoneE164 = '';
            } else {
              const norm = normalizeIndianPhone(rawEmergency);
              if (!norm) return errorResponse(request, env, 400, 'Invalid emergencyPhoneE164');
              emergencyPhoneE164 = norm;
            }
          }

          await env.DB.prepare(
            `UPDATE stickers SET
               display_name = ?, plate_text = ?, show_plate = ?, vehicle_type = ?,
               note = ?, community_label = ?, phone_e164 = ?, whatsapp_e164 = ?,
               emergency_phone_e164 = ?, owner_display_name = ?, contact_mode = ?,
               share_settings_json = ?, status = ?, updated_at = ?
             WHERE id = ? AND owner_id = ?`
          )
            .bind(
              displayName,
              plateText,
              showPlate,
              vehicleType,
              note,
              communityLabel,
              phoneE164,
              whatsappE164,
              emergencyPhoneE164,
              ownerDisplayName,
              contactMode,
              JSON.stringify(nextSettings),
              status,
              nowMs,
              stickerId,
              owner.id
            )
            .run();

          const updated = await getStickerById(env, stickerId);
          return jsonResponse(request, env, { sticker: updated ? mapOwnerSticker(updated) : null });
        }
      }

      // GET /api/owner/sessions
      if (method === 'GET' && path === '/api/owner/sessions') {
        const rows = await env.DB.prepare(
          `SELECT s.id, s.sticker_id, s.owner_id, s.token_hash, s.alert_type, s.reason, s.urgency,
                  s.scanner_name, s.callback_phone, s.status, s.call_request_state,
                  s.grant_expires_at, s.created_at, s.updated_at,
                  st.display_name AS vehicle_name, st.plate_text AS plate_text
           FROM sessions s
           LEFT JOIN stickers st ON st.id = s.sticker_id
           WHERE s.owner_id = ?
           ORDER BY s.updated_at DESC
           LIMIT 100`
        )
          .bind(owner.id)
          .all<SessionRow & { vehicle_name?: string | null; plate_text?: string | null }>();

        const sessionRows = rows.results ?? [];
        const sessions = await Promise.all(
          sessionRows.map(async (s) => {
            const messages = await getSessionMessages(env, s.id);
            return {
              sessionId: s.id,
              stickerId: s.sticker_id,
              vehicleName: s.vehicle_name || 'Vehicle',
              plateText: s.plate_text || '',
              alertType: s.alert_type,
              reason: s.reason,
              urgency: s.urgency,
              scannerName: s.scanner_name,
              callbackPhone: s.callback_phone || undefined,
              status: s.status,
              callRequestState: s.call_request_state,
              grantExpiresAt: s.grant_expires_at ?? undefined,
              createdAt: s.created_at,
              updatedAt: s.updated_at,
              messages,
            };
          })
        );

        return jsonResponse(request, env, { sessions });
      }

      // POST /api/owner/sessions/:sessionId/reply
      const ownerReplyMatch = path.match(/^\/api\/owner\/sessions\/([^/]+)\/reply$/);
      if (method === 'POST' && ownerReplyMatch) {
        const sessionId = safeDecodeSegment(ownerReplyMatch[1]);
        if (!sessionId) return errorResponse(request, env, 400, 'Invalid sessionId');

        const session = await getSessionById(env, sessionId);
        if (!session || session.owner_id !== owner.id) {
          return errorResponse(request, env, 404, 'Session not found');
        }

        const body = await readJsonBody(request);
        const text = cleanString(body.text, 1000);
        if (!text) return errorResponse(request, env, 400, 'Reply text is required');

        const messageId = generateId('msg', 10);
        await env.DB.batch([
          env.DB.prepare(
            `INSERT INTO messages (id, session_id, sender, text, created_at)
             VALUES (?, ?, 'OWNER', ?, ?)`
          ).bind(messageId, session.id, text, nowMs),
          env.DB.prepare('UPDATE sessions SET updated_at = ? WHERE id = ?').bind(nowMs, session.id),
        ]);

        const message: PublicMessage = {
          id: messageId,
          sender: 'OWNER',
          text,
          createdAt: nowMs,
        };
        return jsonResponse(request, env, { message }, 201);
      }

      // POST /api/owner/sessions/:sessionId/call-decision
      const callDecisionMatch = path.match(/^\/api\/owner\/sessions\/([^/]+)\/call-decision$/);
      if (method === 'POST' && callDecisionMatch) {
        const sessionId = safeDecodeSegment(callDecisionMatch[1]);
        if (!sessionId) return errorResponse(request, env, 400, 'Invalid sessionId');

        const session = await getSessionById(env, sessionId);
        if (!session || session.owner_id !== owner.id) {
          return errorResponse(request, env, 404, 'Session not found');
        }

        const body = await readJsonBody(request);
        const decision = typeof body.decision === 'string' ? body.decision.toUpperCase() : '';
        if (decision !== 'APPROVE' && decision !== 'DENY') {
          return errorResponse(request, env, 400, 'decision must be "APPROVE" or "DENY"');
        }

        if (decision === 'APPROVE') {
          const sticker = await getStickerById(env, session.sticker_id);
          const shareSettings = sticker ? resolveShareSettings(sticker) : DEFAULT_SHARE_SETTINGS;
          if (!sticker || !hasAnyCallableChannel(shareSettings)) {
            return errorResponse(
              request,
              env,
              409,
              'Enable Phone Call or WhatsApp in share settings before approving calls'
            );
          }

          const rawMinutes = Number(body.durationMinutes ?? DEFAULT_CALL_GRANT_MINUTES);
          const durationMinutes = Number.isFinite(rawMinutes)
            ? Math.min(MAX_CALL_GRANT_MINUTES, Math.max(MIN_CALL_GRANT_MINUTES, Math.round(rawMinutes)))
            : DEFAULT_CALL_GRANT_MINUTES;
          const grantExpiresAt = nowMs + durationMinutes * 60 * 1000;
          const messageId = generateId('msg', 10);

          await env.DB.batch([
            env.DB.prepare(
              `UPDATE sessions
               SET call_request_state = 'APPROVED', grant_expires_at = ?, updated_at = ?
               WHERE id = ?`
            ).bind(grantExpiresAt, nowMs, session.id),
            env.DB.prepare(
              `INSERT INTO messages (id, session_id, sender, text, created_at)
               VALUES (?, ?, 'SYSTEM', ?, ?)`
            ).bind(
              messageId,
              session.id,
              `Owner approved Call / WhatsApp access for ${durationMinutes} minutes.`,
              nowMs
            ),
          ]);

          return jsonResponse(request, env, { callRequestState: 'APPROVED', grantExpiresAt });
        }

        const messageId = generateId('msg', 10);
        await env.DB.batch([
          env.DB.prepare(
            `UPDATE sessions
             SET call_request_state = 'DENIED', grant_expires_at = NULL, updated_at = ?
             WHERE id = ?`
          ).bind(nowMs, session.id),
          env.DB.prepare(
            `INSERT INTO messages (id, session_id, sender, text, created_at)
             VALUES (?, ?, 'SYSTEM', ?, ?)`
          ).bind(
            messageId,
            session.id,
            'Owner declined call access. Please continue chatting here.',
            nowMs
          ),
        ]);

        return jsonResponse(request, env, { callRequestState: 'DENIED' });
      }

      // POST /api/owner/sessions/:sessionId/block
      const blockMatch = path.match(/^\/api\/owner\/sessions\/([^/]+)\/block$/);
      if (method === 'POST' && blockMatch) {
        const sessionId = safeDecodeSegment(blockMatch[1]);
        if (!sessionId) return errorResponse(request, env, 400, 'Invalid sessionId');

        const session = await getSessionById(env, sessionId);
        if (!session || session.owner_id !== owner.id) {
          return errorResponse(request, env, 404, 'Session not found');
        }

        await env.DB.prepare(
          `UPDATE sessions
           SET status = 'BLOCKED', call_request_state = 'DENIED', grant_expires_at = NULL, updated_at = ?
           WHERE id = ?`
        )
          .bind(nowMs, session.id)
          .run();

        return jsonResponse(request, env, { status: 'BLOCKED' });
      }
    }

    return errorResponse(request, env, 404, 'Not found');
  } catch (err) {
    if (err instanceof PayloadError) {
      return errorResponse(request, env, err.status, err.message);
    }
    console.error('[Worker] Unhandled error:', err instanceof Error ? err.message : 'unknown');
    return errorResponse(request, env, 500, 'Internal server error');
  }
}

export default {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    return handleRequest(request, env, ctx);
  },
} satisfies ExportedHandler<Env>;
