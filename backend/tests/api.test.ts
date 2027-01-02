import { describe, expect, it } from 'vitest';
import {
  ALERT_RATE_LIMIT,
  evaluateRateLimitWindow,
  handleRequest,
} from '../src/index.js';
import { computeUrgency, type Env, type ShareSettings } from '../src/types.js';
import { MockD1Database, createMockExecutionContext } from './mockD1.js';

function createEnv() {
  const db = new MockD1Database();
  const env: Env = {
    DB: db as unknown as D1Database,
    ALLOWED_ORIGINS: 'https://parkping.propnexa.site',
    PUBLIC_WEB_BASE_URL: 'https://parkping.propnexa.site',
  };
  return { db, env };
}

async function apiJson(
  env: Env,
  path: string,
  init: RequestInit = {},
  extraHeaders: Record<string, string> = {}
) {
  const { ctx, waitUntilPromises } = createMockExecutionContext();
  const headers = new Headers(init.headers);
  headers.set('CF-Connecting-IP', '203.0.113.10');
  if (init.body && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  for (const [k, v] of Object.entries(extraHeaders)) {
    headers.set(k, v);
  }
  const res = await handleRequest(new Request(`https://parkping.propnexa.site${path}`, { ...init, headers }), env, ctx);
  await Promise.all(waitUntilPromises);
  const data = (await res.json()) as Record<string, any>;
  return { res, data };
}

async function registerOwnerAndSticker(
  env: Env,
  stickerOverrides: Record<string, unknown> = {}
) {
  const reg = await apiJson(env, '/api/owners/register', {
    method: 'POST',
    body: JSON.stringify({ displayName: 'Aarav Sharma', fcmToken: '' }),
  });
  expect(reg.res.status).toBe(201);
  const ownerToken = reg.data.ownerToken as string;
  const auth = { Authorization: `Bearer ${ownerToken}` };

  const created = await apiJson(
    env,
    '/api/owner/stickers',
    {
      method: 'POST',
      body: JSON.stringify({
        displayName: 'Silver Hyundai i20',
        ownerDisplayName: 'Aarav Sharma',
        plateText: 'KA 01 AB 1234',
        vehicleType: 'HATCHBACK',
        note: 'Basement pillar B2',
        communityLabel: 'Sunrise Residency',
        phoneE164: '+919876543210',
        whatsappE164: '+919876543210',
        emergencyPhoneE164: '+919900112233',
        contactMode: 'PRIVATE',
        ...stickerOverrides,
      }),
    },
    auth
  );
  expect(created.res.status).toBe(201);
  return {
    ownerId: reg.data.ownerId as string,
    ownerToken,
    auth,
    sticker: created.data.sticker as Record<string, any>,
    stickerId: created.data.sticker.stickerId as string,
  };
}

describe('rate limit window math & urgency', () => {
  it('allows up to 5 alerts per 10-minute window then blocks with Retry-After', () => {
    const t0 = 1_700_000_000_000;
    const first = evaluateRateLimitWindow(null, t0, ALERT_RATE_LIMIT.windowMs, 5);
    expect(first).toEqual({ allowed: true, nextWindowStart: t0, nextCount: 1, retryAfterSeconds: 0 });

    const fifth = evaluateRateLimitWindow(
      { window_start: t0, count: 4 },
      t0 + 60_000,
      ALERT_RATE_LIMIT.windowMs,
      5
    );
    expect(fifth.allowed).toBe(true);
    expect(fifth.nextCount).toBe(5);

    const sixth = evaluateRateLimitWindow(
      { window_start: t0, count: 5 },
      t0 + 60_000,
      ALERT_RATE_LIMIT.windowMs,
      5
    );
    expect(sixth.allowed).toBe(false);
    expect(sixth.retryAfterSeconds).toBe(540);

    const afterReset = evaluateRateLimitWindow(
      { window_start: t0, count: 5 },
      t0 + ALERT_RATE_LIMIT.windowMs,
      ALERT_RATE_LIMIT.windowMs,
      5
    );
    expect(afterReset.allowed).toBe(true);
    expect(afterReset.nextCount).toBe(1);
  });

  it('classifies urgent reasons accurately', () => {
    expect(computeUrgency('Towing / Emergency')).toBe('URGENT');
    expect(computeUrgency('Minor scratch')).toBe('URGENT');
    expect(computeUrgency('Blocking exit')).toBe('NORMAL');
    expect(computeUrgency('Lights on')).toBe('NORMAL');
  });
});

describe('strict privacy gating on GET /api/stickers/:id', () => {
  it('NEVER leaks phone or whatsapp in PRIVATE or ASK_FIRST modes', async () => {
    const { env } = createEnv();

    const priv = await registerOwnerAndSticker(env, { contactMode: 'PRIVATE' });
    const privRes = await apiJson(env, `/api/stickers/${priv.stickerId}`);
    expect(privRes.res.status).toBe(200);
    expect(privRes.data.directActions).toBeUndefined();
    expect(privRes.data.emergencyTelUrl).toBeUndefined();
    expect(JSON.stringify(privRes.data)).not.toContain('9876543210');
    expect(JSON.stringify(privRes.data)).not.toContain('9900112233');
    expect(JSON.stringify(privRes.data)).not.toContain('wa.me');
    expect(JSON.stringify(privRes.data)).not.toContain('tel:');

    const ask = await registerOwnerAndSticker(env, { contactMode: 'ASK_FIRST' });
    const askRes = await apiJson(env, `/api/stickers/${ask.stickerId}`);
    expect(askRes.res.status).toBe(200);
    expect(askRes.data.directActions).toBeUndefined();
    expect(JSON.stringify(askRes.data)).not.toContain('9876543210');
    expect(JSON.stringify(askRes.data)).not.toContain('wa.me');
  });

  it('returns directActions in DIRECT mode ONLY when ACTIVE, never when PAUSED or REVOKED', async () => {
    const { env } = createEnv();
    const { auth, stickerId } = await registerOwnerAndSticker(env, {
      contactMode: 'DIRECT',
      shareSettings: { showEmergencyContact: 'DIRECT' },
    });

    const activeRes = await apiJson(env, `/api/stickers/${stickerId}`);
    expect(activeRes.res.status).toBe(200);
    expect(activeRes.data.directActions?.telUrl).toBe('tel:+919876543210');
    expect(activeRes.data.directActions?.whatsappUrl).toContain('https://wa.me/919876543210');
    expect(activeRes.data.emergencyTelUrl).toBe('tel:+919900112233');

    await apiJson(
      env,
      `/api/owner/stickers/${stickerId}`,
      { method: 'PATCH', body: JSON.stringify({ status: 'PAUSED' }) },
      auth
    );
    const pausedRes = await apiJson(env, `/api/stickers/${stickerId}`);
    expect(pausedRes.data.status).toBe('PAUSED');
    expect(pausedRes.data.directActions).toBeUndefined();
    expect(pausedRes.data.emergencyTelUrl).toBeUndefined();
    expect(JSON.stringify(pausedRes.data)).not.toContain('9876543210');

    await apiJson(
      env,
      `/api/owner/stickers/${stickerId}`,
      { method: 'PATCH', body: JSON.stringify({ status: 'REVOKED' }) },
      auth
    );
    const revokedRes = await apiJson(env, `/api/stickers/${stickerId}`);
    expect(revokedRes.data.status).toBe('REVOKED');
    expect(revokedRes.data.directActions).toBeUndefined();
    expect(revokedRes.data.emergencyTelUrl).toBeUndefined();
  });
});

describe('granular shareSettings enforcement (every toggle)', () => {
  it('omits every disabled identity field and gates every contact channel independently', async () => {
    const { env } = createEnv();
    const maxPrivate: ShareSettings = {
      showOwnerName: false,
      showVehicleName: false,
      showPlate: 'HIDDEN',
      showNote: false,
      showCommunityLabel: false,
      showPhoneCall: 'HIDDEN',
      showWhatsApp: 'HIDDEN',
      allowCallbackRequest: false,
      allowLiveChat: false,
      showEmergencyContact: 'HIDDEN',
    };

    const { auth, stickerId } = await registerOwnerAndSticker(env, { shareSettings: maxPrivate });
    const hiddenRes = await apiJson(env, `/api/stickers/${stickerId}`);
    expect(hiddenRes.res.status).toBe(200);
    expect(hiddenRes.data.ownerDisplayName).toBeUndefined();
    expect(hiddenRes.data.displayName).toBeUndefined();
    expect(hiddenRes.data.plateText).toBeUndefined();
    expect(hiddenRes.data.note).toBeUndefined();
    expect(hiddenRes.data.communityLabel).toBeUndefined();
    expect(hiddenRes.data.directActions).toBeUndefined();
    expect(hiddenRes.data.emergencyTelUrl).toBeUndefined();

    // Rejects disabled callback, chat, and call-access requests
    const cbDenied = await apiJson(env, `/api/stickers/${stickerId}/alerts`, {
      method: 'POST',
      body: JSON.stringify({
        alertType: 'CALLBACK_REQUEST',
        reason: 'Blocking exit',
        message: 'Please call me',
        callbackPhone: '9876543210',
      }),
    });
    expect(cbDenied.res.status).toBe(403);

    const chatDenied = await apiJson(env, `/api/stickers/${stickerId}/alerts`, {
      method: 'POST',
      body: JSON.stringify({
        alertType: 'MESSAGE',
        reason: 'Lights on',
        message: 'Your lights are on',
      }),
    });
    expect(chatDenied.res.status).toBe(403);

    const callReqDenied = await apiJson(env, `/api/stickers/${stickerId}/alerts`, {
      method: 'POST',
      body: JSON.stringify({
        alertType: 'CALL_ACCESS_REQUEST',
        reason: 'Towing / Emergency',
        message: 'Need to call',
      }),
    });
    expect(callReqDenied.res.status).toBe(403);

    // Enable ONLY WhatsApp DIRECT, owner name, vehicle name, FULL plate, note, community, emergency
    const selective: ShareSettings = {
      showOwnerName: true,
      showVehicleName: true,
      showPlate: 'FULL',
      showNote: true,
      showCommunityLabel: true,
      showPhoneCall: 'HIDDEN',
      showWhatsApp: 'DIRECT',
      allowCallbackRequest: true,
      allowLiveChat: true,
      showEmergencyContact: 'DIRECT',
    };
    await apiJson(
      env,
      `/api/owner/stickers/${stickerId}`,
      { method: 'PATCH', body: JSON.stringify({ shareSettings: selective }) },
      auth
    );
    const selRes = await apiJson(env, `/api/stickers/${stickerId}`);
    expect(selRes.data.ownerDisplayName).toBe('Aarav Sharma');
    expect(selRes.data.displayName).toBe('Silver Hyundai i20');
    expect(selRes.data.plateText).toBe('KA 01 AB 1234');
    expect(selRes.data.note).toBe('Basement pillar B2');
    expect(selRes.data.communityLabel).toBe('Sunrise Residency');
    expect(selRes.data.directActions?.telUrl).toBeUndefined();
    expect(selRes.data.directActions?.whatsappUrl).toContain('https://wa.me/919876543210');
    expect(selRes.data.emergencyTelUrl).toBe('tel:+919900112233');

    // Switch plate to MASKED and phone to DIRECT / WhatsApp HIDDEN
    await apiJson(
      env,
      `/api/owner/stickers/${stickerId}`,
      {
        method: 'PATCH',
        body: JSON.stringify({
          shareSettings: {
            showPlate: 'MASKED',
            showPhoneCall: 'DIRECT',
            showWhatsApp: 'HIDDEN',
          },
        }),
      },
      auth
    );
    const maskedRes = await apiJson(env, `/api/stickers/${stickerId}`);
    expect(maskedRes.data.plateText).toBe('KA 01 •• 1234');
    expect(maskedRes.data.directActions?.telUrl).toBe('tel:+919876543210');
    expect(maskedRes.data.directActions?.whatsappUrl).toBeUndefined();
  });
});

describe('session approvedActions gating, expiry, honeypot & rate limiting', () => {
  it('only returns approvedActions when APPROVED, unexpired, valid token, and non-HIDDEN channel', async () => {
    const { db, env } = createEnv();
    const { auth, stickerId } = await registerOwnerAndSticker(env, {
      shareSettings: {
        showPhoneCall: 'ASK_FIRST',
        showWhatsApp: 'HIDDEN',
        allowCallbackRequest: true,
        allowLiveChat: true,
      },
    });

    const alert = await apiJson(env, `/api/stickers/${stickerId}/alerts`, {
      method: 'POST',
      body: JSON.stringify({
        alertType: 'MESSAGE',
        reason: 'Blocking exit',
        message: 'Could you please move your car?',
      }),
    });
    expect(alert.res.status).toBe(201);
    const { sessionId, sessionToken } = alert.data;

    // Invalid token -> 401
    const badTok = await apiJson(env, `/api/sessions/${sessionId}?token=wrong-token`);
    expect(badTok.res.status).toBe(401);

    // Before approval -> NO approvedActions
    const before = await apiJson(env, `/api/sessions/${sessionId}?token=${sessionToken}`);
    expect(before.res.status).toBe(200);
    expect(before.data.approvedActions).toBeUndefined();

    // Scanner requests call -> PENDING
    const reqCall = await apiJson(env, `/api/sessions/${sessionId}/request-call`, {
      method: 'POST',
      body: JSON.stringify({ token: sessionToken, note: 'Urgent gate block' }),
    });
    expect(reqCall.res.status).toBe(200);
    expect(reqCall.data.callRequestState).toBe('PENDING');

    // Owner approves for 15 minutes -> returns ONLY telUrl (because WhatsApp is HIDDEN!)
    const approve = await apiJson(
      env,
      `/api/owner/sessions/${sessionId}/call-decision`,
      { method: 'POST', body: JSON.stringify({ decision: 'APPROVE', durationMinutes: 15 }) },
      auth
    );
    expect(approve.res.status).toBe(200);
    expect(approve.data.callRequestState).toBe('APPROVED');

    const approved = await apiJson(env, `/api/sessions/${sessionId}?token=${sessionToken}`);
    expect(approved.res.status).toBe(200);
    expect(approved.data.approvedActions?.telUrl).toBe('tel:+919876543210');
    expect(approved.data.approvedActions?.whatsappUrl).toBeUndefined();

    // Force grant expiry -> approvedActions must be omitted immediately!
    const row = db.sessions.get(sessionId);
    if (row) row.grant_expires_at = Date.now() - 1000;

    const expired = await apiJson(env, `/api/sessions/${sessionId}?token=${sessionToken}`);
    expect(expired.res.status).toBe(200);
    expect(expired.data.approvedActions).toBeUndefined();
    expect(JSON.stringify(expired.data)).not.toContain('9876543210');

    // Owner inbox must include joined vehicleName and plateText
    const inbox = await apiJson(env, '/api/owner/sessions', {}, auth);
    expect(inbox.res.status).toBe(200);
    expect(inbox.data.sessions).toHaveLength(1);
    expect(inbox.data.sessions[0].vehicleName).toBe('Silver Hyundai i20');
    expect(inbox.data.sessions[0].plateText).toBe('KA 01 AB 1234');
  });

  it('silently drops honeypot spam and enforces 5 alerts / 10min rate limit', async () => {
    const { db, env } = createEnv();
    const { stickerId } = await registerOwnerAndSticker(env, { contactMode: 'ASK_FIRST' });

    const spam = await apiJson(env, `/api/stickers/${stickerId}/alerts`, {
      method: 'POST',
      body: JSON.stringify({
        alertType: 'MESSAGE',
        reason: 'Other',
        message: 'Buy cheap watches',
        website: 'https://spam.example.com',
      }),
    });
    expect(spam.res.status).toBe(201);
    expect(db.sessions.size).toBe(0);

    for (let i = 0; i < 5; i++) {
      const ok = await apiJson(env, `/api/stickers/${stickerId}/alerts`, {
        method: 'POST',
        body: JSON.stringify({
          alertType: 'MESSAGE',
          reason: 'Lights on',
          message: `Alert #${i + 1}`,
        }),
      });
      expect(ok.res.status).toBe(201);
    }

    const limited = await apiJson(env, `/api/stickers/${stickerId}/alerts`, {
      method: 'POST',
      body: JSON.stringify({
        alertType: 'MESSAGE',
        reason: 'Lights on',
        message: 'Alert #6 should be blocked',
      }),
    });
    expect(limited.res.status).toBe(429);
    expect(Number(limited.res.headers.get('Retry-After'))).toBeGreaterThan(0);
  });

  it('enforces strict CORS allow-list and payload size caps', async () => {
    const { env } = createEnv();
    const allowed = await apiJson(env, '/api/health', {}, { Origin: 'https://parkping.propnexa.site' });
    expect(allowed.res.headers.get('Access-Control-Allow-Origin')).toBe('https://parkping.propnexa.site');

    const disallowed = await apiJson(env, '/api/health', {}, { Origin: 'https://evil.example.com' });
    expect(disallowed.res.headers.get('Access-Control-Allow-Origin')).toBeNull();

    const { stickerId } = await registerOwnerAndSticker(env);
    const huge = await apiJson(env, `/api/stickers/${stickerId}/alerts`, {
      method: 'POST',
      body: JSON.stringify({
        alertType: 'MESSAGE',
        reason: 'Other',
        message: 'x'.repeat(20_000),
      }),
    });
    expect(huge.res.status).toBe(413);
  });
});
