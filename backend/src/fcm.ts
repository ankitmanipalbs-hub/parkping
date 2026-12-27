import { bytesToBase64Url } from './phoneUtils.js';
import type { Env, FcmAlertPayload } from './types.js';

export const FCM_URGENT_CHANNEL_ID = 'parkping_urgent';

const GOOGLE_OAUTH_TOKEN_URL = 'https://oauth2.googleapis.com/token';
const FCM_SCOPE = 'https://www.googleapis.com/auth/firebase.messaging';

export interface FirebaseServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string;
  token_uri?: string;
}

export interface FcmSendResult {
  sent: boolean;
  skipped: boolean;
  reason?: string;
  status?: number;
}

interface CachedAccessToken {
  clientEmail: string;
  token: string;
  expiresAtSec: number;
}

let cachedToken: CachedAccessToken | null = null;

/** Clears the in-memory OAuth2 access token cache (used in tests). */
export function resetFcmTokenCache(): void {
  cachedToken = null;
}

/**
 * Parses and validates Firebase service account JSON secret.
 * Returns null if unset or malformed (never throws or logs secrets).
 */
export function parseServiceAccount(rawJson: string | undefined): FirebaseServiceAccount | null {
  if (!rawJson || !rawJson.trim()) return null;
  try {
    const parsed = JSON.parse(rawJson) as Partial<FirebaseServiceAccount>;
    if (
      typeof parsed.project_id === 'string' &&
      parsed.project_id.trim() &&
      typeof parsed.client_email === 'string' &&
      parsed.client_email.trim() &&
      typeof parsed.private_key === 'string' &&
      parsed.private_key.includes('PRIVATE KEY')
    ) {
      return {
        project_id: parsed.project_id.trim(),
        client_email: parsed.client_email.trim(),
        private_key: parsed.private_key.replace(/\\n/g, '\n'),
        token_uri:
          typeof parsed.token_uri === 'string' && parsed.token_uri.startsWith('https://')
            ? parsed.token_uri
            : GOOGLE_OAUTH_TOKEN_URL,
      };
    }
    return null;
  } catch {
    return null;
  }
}

function pemToArrayBuffer(pem: string): ArrayBuffer {
  const base64 = pem
    .replace(/-----BEGIN [A-Z0-9 ]+-----/g, '')
    .replace(/-----END [A-Z0-9 ]+-----/g, '')
    .replace(/\s+/g, '');
  const binary = atob(base64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

function jsonToBase64Url(value: unknown): string {
  const bytes = new TextEncoder().encode(JSON.stringify(value));
  return bytesToBase64Url(bytes);
}

/**
 * Signs a Google OAuth2 RS256 JWT assertion using zero-dependency Web Crypto.
 */
export async function createServiceAccountJwt(
  serviceAccount: FirebaseServiceAccount,
  nowSec = Math.floor(Date.now() / 1000)
): Promise<string> {
  const header = { alg: 'RS256', typ: 'JWT' };
  const audience = serviceAccount.token_uri ?? GOOGLE_OAUTH_TOKEN_URL;
  const payload = {
    iss: serviceAccount.client_email,
    sub: serviceAccount.client_email,
    aud: audience,
    scope: FCM_SCOPE,
    iat: nowSec,
    exp: nowSec + 3600,
  };

  const signingInput = `${jsonToBase64Url(header)}.${jsonToBase64Url(payload)}`;
  const keyBuffer = pemToArrayBuffer(serviceAccount.private_key);
  const cryptoKey = await crypto.subtle.importKey(
    'pkcs8',
    keyBuffer,
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
    false,
    ['sign']
  );

  const signature = await crypto.subtle.sign(
    'RSASSA-PKCS1-v1_5',
    cryptoKey,
    new TextEncoder().encode(signingInput)
  );

  return `${signingInput}.${bytesToBase64Url(new Uint8Array(signature))}`;
}

async function getGoogleAccessToken(
  serviceAccount: FirebaseServiceAccount,
  fetchImpl: typeof fetch,
  nowSec = Math.floor(Date.now() / 1000)
): Promise<string> {
  if (
    cachedToken &&
    cachedToken.clientEmail === serviceAccount.client_email &&
    cachedToken.expiresAtSec - 120 > nowSec
  ) {
    return cachedToken.token;
  }

  const assertion = await createServiceAccountJwt(serviceAccount, nowSec);
  const tokenUrl = serviceAccount.token_uri ?? GOOGLE_OAUTH_TOKEN_URL;
  const body = new URLSearchParams({
    grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
    assertion,
  });

  const response = await fetchImpl(tokenUrl, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: body.toString(),
  });

  if (!response.ok) {
    throw new Error(`OAuth2 token exchange failed with status ${response.status}`);
  }

  const data = (await response.json()) as { access_token?: string; expires_in?: number };
  if (!data.access_token) {
    throw new Error('OAuth2 response did not include access_token');
  }

  const expiresIn = typeof data.expires_in === 'number' && data.expires_in > 0 ? data.expires_in : 3600;
  cachedToken = {
    clientEmail: serviceAccount.client_email,
    token: data.access_token,
    expiresAtSec: nowSec + expiresIn,
  };
  return data.access_token;
}

/**
 * Builds the exact FCM HTTP v1 high-priority data-only message body.
 * Intentionally omits `android.notification` so Android always wakes
 * ParkPingMessagingService.onMessageReceived and plays the user's dynamic car tone.
 * `channel_id: "parkping_urgent"` is passed in `data` for the app's full-screen notification.
 */
export function buildFcmMessage(
  deviceToken: string,
  payload: FcmAlertPayload
): {
  message: {
    token: string;
    data: Record<string, string>;
    android: { priority: 'high'; ttl: string; direct_boot_ok: boolean };
  };
} {
  return {
    message: {
      token: deviceToken,
      data: {
        alertType: String(payload.alertType),
        urgency: String(payload.urgency),
        stickerId: String(payload.stickerId),
        sessionId: String(payload.sessionId),
        vehicleName: String(payload.vehicleName).slice(0, 120),
        plateText: String(payload.plateText).slice(0, 40),
        reason: String(payload.reason).slice(0, 80),
        messagePreview: String(payload.messagePreview).slice(0, 240),
        callbackPhone: String(payload.callbackPhone).slice(0, 24),
        scannerName: String(payload.scannerName).slice(0, 80),
        channel_id: FCM_URGENT_CHANNEL_ID,
      },
      android: {
        priority: 'high',
        ttl: '120s',
        direct_boot_ok: true,
      },
    },
  };
}

export interface SendFcmOptions {
  fetchImpl?: typeof fetch;
  nowSec?: number;
}

/**
 * Sends a high-priority data-only FCM HTTP v1 push notification.
 * Gracefully logs and skips if FIREBASE_SERVICE_ACCOUNT_JSON or deviceToken is unset.
 */
export async function sendFcmAlert(
  env: Pick<Env, 'FIREBASE_SERVICE_ACCOUNT_JSON'>,
  deviceToken: string | null | undefined,
  payload: FcmAlertPayload,
  options: SendFcmOptions = {}
): Promise<FcmSendResult> {
  if (!deviceToken || !deviceToken.trim()) {
    console.info('[FCM] Skipping push: owner has no registered fcmToken');
    return { sent: false, skipped: true, reason: 'missing_device_token' };
  }

  if (!env.FIREBASE_SERVICE_ACCOUNT_JSON || !env.FIREBASE_SERVICE_ACCOUNT_JSON.trim()) {
    console.info('[FCM] Skipping push: FIREBASE_SERVICE_ACCOUNT_JSON secret not configured');
    return { sent: false, skipped: true, reason: 'missing_service_account' };
  }

  const serviceAccount = parseServiceAccount(env.FIREBASE_SERVICE_ACCOUNT_JSON);
  if (!serviceAccount) {
    console.warn('[FCM] Skipping push: FIREBASE_SERVICE_ACCOUNT_JSON is invalid');
    return { sent: false, skipped: true, reason: 'invalid_service_account' };
  }

  const fetchImpl = options.fetchImpl ?? fetch;

  try {
    const accessToken = await getGoogleAccessToken(serviceAccount, fetchImpl, options.nowSec);
    const endpoint = `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(
      serviceAccount.project_id
    )}/messages:send`;

    const response = await fetchImpl(endpoint, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${accessToken}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(buildFcmMessage(deviceToken.trim(), payload)),
    });

    if (!response.ok) {
      // Never log response bodies verbatim in case of reflected tokens; status is sufficient.
      console.warn(`[FCM] Send failed with HTTP status ${response.status}`);
      return { sent: false, skipped: false, reason: 'fcm_http_error', status: response.status };
    }

    return { sent: true, skipped: false, status: response.status };
  } catch (err) {
    const message = err instanceof Error ? err.message : 'unknown_error';
    console.warn(`[FCM] Send error: ${message}`);
    return { sent: false, skipped: false, reason: 'fcm_exception' };
  }
}
