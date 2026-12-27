import { beforeEach, describe, expect, it, vi } from 'vitest';
import {
  FCM_URGENT_CHANNEL_ID,
  buildFcmMessage,
  createServiceAccountJwt,
  parseServiceAccount,
  resetFcmTokenCache,
  sendFcmAlert,
} from '../src/fcm.js';
import type { FcmAlertPayload } from '../src/types.js';

const samplePayload: FcmAlertPayload = {
  alertType: 'CALLBACK_REQUEST',
  urgency: 'URGENT',
  stickerId: 'pk_demo1',
  sessionId: 'ses_demo1',
  vehicleName: 'White Swift',
  plateText: 'KA 01 •• 1234',
  reason: 'Towing / Emergency',
  messagePreview: 'Traffic police towing near gate 2!',
  callbackPhone: '+919876543210',
  scannerName: 'Rahul',
};

function arrayBufferToPem(buffer: ArrayBuffer): string {
  const bytes = new Uint8Array(buffer);
  let binary = '';
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  const b64 = btoa(binary);
  const lines = b64.match(/.{1,64}/g) ?? [];
  return `-----BEGIN PRIVATE KEY-----\n${lines.join('\n')}\n-----END PRIVATE KEY-----`;
}

describe('FCM HTTP v1 sender', () => {
  beforeEach(() => {
    resetFcmTokenCache();
  });

  it('gracefully skips when service account secret or device token is unset', async () => {
    const noToken = await sendFcmAlert(
      { FIREBASE_SERVICE_ACCOUNT_JSON: '' },
      null,
      samplePayload
    );
    expect(noToken).toEqual({ sent: false, skipped: true, reason: 'missing_device_token' });

    const noSecret = await sendFcmAlert(
      { FIREBASE_SERVICE_ACCOUNT_JSON: undefined },
      'fcm-device-token',
      samplePayload
    );
    expect(noSecret).toEqual({ sent: false, skipped: true, reason: 'missing_service_account' });

    const badSecret = await sendFcmAlert(
      { FIREBASE_SERVICE_ACCOUNT_JSON: '{not-valid-json' },
      'fcm-device-token',
      samplePayload
    );
    expect(badSecret).toEqual({ sent: false, skipped: true, reason: 'invalid_service_account' });
    expect(parseServiceAccount('{"project_id":"only-one"}')).toBeNull();
  });

  it('builds a high-priority data-only payload with all required string keys and channel_id', () => {
    const body = buildFcmMessage('device-abc', samplePayload);
    expect(body.message.token).toBe('device-abc');
    expect(body.message.android.priority).toBe('high');
    // Must be strictly data-only (no notification block) so Android invokes onMessageReceived
    expect('notification' in body.message).toBe(false);
    expect('notification' in body.message.android).toBe(false);

    const requiredKeys = [
      'alertType',
      'urgency',
      'stickerId',
      'sessionId',
      'vehicleName',
      'plateText',
      'reason',
      'messagePreview',
      'callbackPhone',
      'scannerName',
      'channel_id',
    ];
    for (const key of requiredKeys) {
      expect(typeof body.message.data[key]).toBe('string');
    }
    expect(body.message.data.channel_id).toBe(FCM_URGENT_CHANNEL_ID);
    expect(body.message.data.urgency).toBe('URGENT');
  });

  it('signs a valid RS256 JWT, caches OAuth2 token, and sends to FCM HTTP v1', async () => {
    const keyPair = (await crypto.subtle.generateKey(
      {
        name: 'RSASSA-PKCS1-v1_5',
        modulusLength: 2048,
        publicExponent: new Uint8Array([1, 0, 1]),
        hash: 'SHA-256',
      },
      true,
      ['sign', 'verify']
    )) as CryptoKeyPair;
    const pkcs8 = (await crypto.subtle.exportKey('pkcs8', keyPair.privateKey)) as ArrayBuffer;
    const sa = {
      project_id: 'parkping-free',
      client_email: 'fcm@parkping-free.iam.gserviceaccount.com',
      private_key: arrayBufferToPem(pkcs8),
    };

    const jwt = await createServiceAccountJwt(sa, 1700000000);
    expect(jwt.split('.').length).toBe(3);

    const fetchMock = vi.fn<typeof fetch>(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url.includes('oauth2.googleapis.com/token')) {
        return new Response(JSON.stringify({ access_token: 'mock-oauth-token', expires_in: 3600 }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.includes('fcm.googleapis.com/v1/projects/parkping-free/messages:send')) {
        return new Response(JSON.stringify({ name: 'projects/parkping-free/messages/123' }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      return new Response('unexpected', { status: 500 });
    });

    const env = { FIREBASE_SERVICE_ACCOUNT_JSON: JSON.stringify(sa) };
    const first = await sendFcmAlert(env, 'dev-1', samplePayload, {
      fetchImpl: fetchMock,
      nowSec: 1700000000,
    });
    const second = await sendFcmAlert(env, 'dev-2', samplePayload, {
      fetchImpl: fetchMock,
      nowSec: 1700000100,
    });

    expect(first.sent).toBe(true);
    expect(second.sent).toBe(true);
    // OAuth2 token endpoint called once (cached for second send!), FCM endpoint called twice.
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });
});
