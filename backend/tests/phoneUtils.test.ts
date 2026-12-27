import { describe, expect, it } from 'vitest';
import {
  buildContactActions,
  buildTelUrl,
  buildWhatsappUrl,
  formatPlateByVisibility,
  generateId,
  generateRecoveryCode,
  generateToken,
  maskPlate,
  normalizeIndianPhone,
  sha256Hex,
  timingSafeEqualHex,
} from '../src/phoneUtils.js';

describe('normalizeIndianPhone', () => {
  it('normalizes 10-digit Indian mobile numbers to +91 E.164', () => {
    expect(normalizeIndianPhone('9876543210')).toBe('+919876543210');
    expect(normalizeIndianPhone('98765 43210')).toBe('+919876543210');
    expect(normalizeIndianPhone('6123-456-789')).toBe('+916123456789');
  });

  it('normalizes 0-prefixed, 91-prefixed, and +91 numbers', () => {
    expect(normalizeIndianPhone('09876543210')).toBe('+919876543210');
    expect(normalizeIndianPhone('919876543210')).toBe('+919876543210');
    expect(normalizeIndianPhone('+91 98765-43210')).toBe('+919876543210');
  });

  it('accepts valid international E.164 numbers with explicit +', () => {
    expect(normalizeIndianPhone('+14155552671')).toBe('+14155552671');
    expect(normalizeIndianPhone('+447700900123')).toBe('+447700900123');
  });

  it('rejects invalid phone numbers', () => {
    expect(normalizeIndianPhone('')).toBeNull();
    expect(normalizeIndianPhone('12345')).toBeNull();
    expect(normalizeIndianPhone('5876543210')).toBeNull(); // Indian mobile starts 6-9
    expect(normalizeIndianPhone('+9112345')).toBeNull();
    expect(normalizeIndianPhone('abcdefghij')).toBeNull();
  });
});

describe('maskPlate & formatPlateByVisibility', () => {
  it('masks standard Indian license plates cleanly', () => {
    expect(maskPlate('KA 01 AB 1234')).toBe('KA 01 •• 1234');
    expect(maskPlate('ka01ab1234')).toBe('KA 01 •• 1234');
    expect(maskPlate('MH 12 A 1234')).toBe('MH 12 • 1234');
    expect(maskPlate('DL 1C AB 1234')).toBe('DL 1C •• 1234');
  });

  it('masks BH-series Indian license plates', () => {
    expect(maskPlate('22 BH 1234 AB')).toBe('22 BH •••• AB');
    expect(maskPlate('22bh1234ab')).toBe('22 BH •••• AB');
    expect(maskPlate('24 BH 9876 Z')).toBe('24 BH •••• Z');
  });

  it('handles HIDDEN, MASKED, and FULL visibility modes', () => {
    expect(formatPlateByVisibility('KA 01 AB 1234', 'HIDDEN')).toBe('');
    expect(formatPlateByVisibility('KA 01 AB 1234', 'MASKED')).toBe('KA 01 •• 1234');
    expect(formatPlateByVisibility('ka 01 ab 1234', 'FULL')).toBe('KA 01 AB 1234');
  });
});

describe('URL builders', () => {
  it('builds tel: and prefilled wa.me links', () => {
    expect(buildTelUrl('9876543210')).toBe('tel:+919876543210');

    const wa = buildWhatsappUrl('+91 98765 43210', {
      vehicleName: 'White Honda City',
      plateText: 'KA 01 •• 1234',
      reason: 'Blocking exit',
    });
    expect(wa.startsWith('https://wa.me/919876543210?text=')).toBe(true);
    const decoded = decodeURIComponent(wa.split('?text=')[1]);
    expect(decoded).toContain('White Honda City');
    expect(decoded).toContain('KA 01 •• 1234');
    expect(decoded).toContain('Blocking exit');
  });

  it('omits disabled channels in buildContactActions', () => {
    const phoneOnly = buildContactActions('+919876543210', '+919876543210', {}, {
      includePhone: true,
      includeWhatsApp: false,
    });
    expect(phoneOnly?.telUrl).toBe('tel:+919876543210');
    expect(phoneOnly?.whatsappUrl).toBeUndefined();

    const waOnly = buildContactActions('+919876543210', '+919876543210', {}, {
      includePhone: false,
      includeWhatsApp: true,
    });
    expect(waOnly?.telUrl).toBeUndefined();
    expect(waOnly?.whatsappUrl).toContain('https://wa.me/919876543210');

    const none = buildContactActions('+919876543210', '+919876543210', {}, {
      includePhone: false,
      includeWhatsApp: false,
    });
    expect(none).toBeUndefined();
  });
});

describe('CSPRNG IDs, tokens, and SHA-256 hashing', () => {
  it('generates unique high-entropy IDs, tokens, and formatted recovery codes', () => {
    const id1 = generateId('pk', 6);
    const id2 = generateId('pk', 6);
    expect(id1.startsWith('pk_')).toBe(true);
    expect(id1).not.toBe(id2);

    const t1 = generateToken(32);
    const t2 = generateToken(32);
    expect(t1.length).toBeGreaterThanOrEqual(40);
    expect(t1).not.toBe(t2);

    const code = generateRecoveryCode();
    expect(code).toMatch(/^PP-[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}$/);
  });

  it('computes deterministic SHA-256 hex digests and compares in constant time', async () => {
    const digest = await sha256Hex('parkping-test-token');
    expect(digest).toMatch(/^[0-9a-f]{64}$/);
    expect(digest).toBe(await sha256Hex('parkping-test-token'));
    expect(digest).not.toBe(await sha256Hex('parkping-other-token'));

    expect(timingSafeEqualHex(digest, digest)).toBe(true);
    expect(timingSafeEqualHex(digest, await sha256Hex('parkping-other-token'))).toBe(false);
    expect(timingSafeEqualHex(digest, digest.slice(0, 10))).toBe(false);
    expect(timingSafeEqualHex('', '')).toBe(false);
  });
});
