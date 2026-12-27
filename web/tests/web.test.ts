import assert from 'node:assert/strict';
import test from 'node:test';
import { ApiError, DemoApiClient } from '../src/api.ts';
import {
  appendWhatsappReason,
  escapeHtml,
  formatCountdown,
  isGrantActive,
  isUrgentReason,
  normalizeIndianPhone,
  parseRoute,
  resolveShareSettings,
} from '../src/utils.ts';

test('parseRoute supports /s/:id, subpath /parkping/s/:id, ?id=:id, and ?demo=1', () => {
  assert.deepEqual(parseRoute('/s/abc-123', ''), {
    stickerId: 'abc-123',
    isDemo: false,
    demoMode: undefined,
    demoStatus: undefined,
    apiBaseOverride: undefined,
  });

  assert.equal(parseRoute('/parkping/s/ka01-4821/', '').stickerId, 'ka01-4821');
  assert.equal(parseRoute('/', '?id=gh-pages-99').stickerId, 'gh-pages-99');

  const demo = parseRoute('/', '?demo=1&mode=private&status=paused');
  assert.equal(demo.isDemo, true);
  assert.equal(demo.stickerId, 'demo-city-4821');
  assert.equal(demo.demoMode, 'PRIVATE');
  assert.equal(demo.demoStatus, 'PAUSED');

  assert.equal(parseRoute('/', '').stickerId, null);
});

test('normalizeIndianPhone validates and formats Indian mobile numbers', () => {
  const ok1 = normalizeIndianPhone('9876543210');
  assert.equal(ok1.valid, true);
  assert.equal(ok1.e164, '+919876543210');
  assert.equal(ok1.display, '+91 98765 43210');

  const ok2 = normalizeIndianPhone('+91 98765-43210');
  assert.equal(ok2.valid, true);
  assert.equal(ok2.e164, '+919876543210');

  const ok3 = normalizeIndianPhone('09876543210');
  assert.equal(ok3.valid, true);
  assert.equal(ok3.digits10, '9876543210');

  assert.equal(normalizeIndianPhone('').valid, false);
  assert.equal(normalizeIndianPhone('98765').valid, false);
  assert.equal(normalizeIndianPhone('1234567890').valid, false);
});

test('escapeHtml neutralizes HTML injection', () => {
  assert.equal(
    escapeHtml('<script>alert("x&y")</script>'),
    '&lt;script&gt;alert(&quot;x&amp;y&quot;)&lt;/script&gt;'
  );
});

test('isUrgentReason detects urgent alerts', () => {
  assert.equal(isUrgentReason('Towing / Emergency'), true);
  assert.equal(isUrgentReason('Minor scratch'), true);
  assert.equal(isUrgentReason('Lights on'), false);
  assert.equal(isUrgentReason('Blocking exit'), false);
});

test('appendWhatsappReason adds context only when missing', () => {
  const withText = appendWhatsappReason(
    'https://wa.me/919876500001',
    'Blocking exit',
    'KA 01 •• 4821'
  );
  const parsed = new URL(withText);
  assert.match(parsed.searchParams.get('text') || '', /Blocking exit/);
  assert.match(parsed.searchParams.get('text') || '', /KA 01/);

  const already = 'https://wa.me/919876500001?text=Hello';
  assert.equal(appendWhatsappReason(already, 'Lights on'), already);
});

test('resolveShareSettings applies defaults and backward-compatible fallbacks', () => {
  const priv = resolveShareSettings({ contactMode: 'PRIVATE', showPlate: false });
  assert.equal(priv.showPlate, 'HIDDEN');
  assert.equal(priv.showPhoneCall, 'HIDDEN');
  assert.equal(priv.showWhatsApp, 'HIDDEN');
  assert.equal(priv.allowCallbackRequest, true);
  assert.equal(priv.allowLiveChat, true);
  assert.equal(priv.showOwnerName, false);
  assert.equal(priv.showEmergencyContact, 'HIDDEN');

  const override = resolveShareSettings({
    contactMode: 'DIRECT',
    showPlate: true,
    shareSettings: {
      showPhoneCall: 'HIDDEN',
      showWhatsApp: 'DIRECT',
      showPlate: 'FULL',
      allowCallbackRequest: false,
    },
  });
  assert.equal(override.showPhoneCall, 'HIDDEN');
  assert.equal(override.showWhatsApp, 'DIRECT');
  assert.equal(override.showPlate, 'FULL');
  assert.equal(override.allowCallbackRequest, false);
});

test('DemoApiClient strictly gates every ShareSettings toggle', async () => {
  const client = new DemoApiClient({
    shareSettings: {
      showOwnerName: false,
      showVehicleName: false,
      showPlate: 'HIDDEN',
      showNote: false,
      showCommunityLabel: false,
      showPhoneCall: 'DIRECT',
      showWhatsApp: 'HIDDEN',
      allowCallbackRequest: false,
      allowLiveChat: false,
      showEmergencyContact: 'HIDDEN',
    },
  });

  const sticker = await client.getSticker('demo-test');
  assert.equal(sticker.ownerDisplayName, null);
  assert.equal(sticker.displayName, null);
  assert.equal(sticker.plateText, null);
  assert.equal(sticker.showPlate, false);
  assert.equal(sticker.note, null);
  assert.equal(sticker.communityLabel, null);
  assert.ok(sticker.directActions?.telUrl);
  assert.equal(sticker.directActions?.whatsappUrl, undefined);
  assert.equal(sticker.emergencyTelUrl, null);

  await assert.rejects(
    () =>
      client.createAlert('demo-test', {
        alertType: 'CALLBACK_REQUEST',
        reason: 'Blocking exit',
        message: 'Test',
        callbackPhone: '+919876543210',
      }),
    (err: unknown) => err instanceof ApiError && err.status === 403
  );

  await assert.rejects(
    () =>
      client.createAlert('demo-test', {
        alertType: 'MESSAGE',
        reason: 'Blocking exit',
        message: 'Test',
      }),
    (err: unknown) => err instanceof ApiError && err.status === 403
  );

  // Flip all identity + emergency + full plate ON
  client.setDemoConfig({
    shareSettings: {
      showOwnerName: true,
      showVehicleName: true,
      showPlate: 'FULL',
      showNote: true,
      showCommunityLabel: true,
      showEmergencyContact: 'DIRECT',
      showWhatsApp: 'ASK_FIRST',
    },
  });

  const openSticker = await client.getSticker('demo-test');
  assert.equal(openSticker.ownerDisplayName, 'Rahul Sharma');
  assert.equal(openSticker.displayName, 'White Honda City ZX');
  assert.equal(openSticker.plateText, 'KA 01 AB 4821');
  assert.ok(openSticker.note);
  assert.ok(openSticker.communityLabel);
  assert.ok(openSticker.emergencyTelUrl?.startsWith('tel:'));

  client.resetDemo();
});

test('grant expiry helpers work accurately', () => {
  assert.equal(isGrantActive(Date.now() + 60_000), true);
  assert.equal(isGrantActive(Date.now() - 1_000), false);
  assert.equal(formatCountdown(Date.now() - 1_000), 'Expired');
  assert.match(formatCountdown(Date.now() + 65_000) || '', /^1:0[45]$/);
});
