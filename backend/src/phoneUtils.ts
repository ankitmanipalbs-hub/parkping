import type { ContactActions } from './types.js';

const RECOVERY_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';

/**
 * Normalizes Indian (+91) and international E.164 phone numbers.
 * Accepts:
 *   - 10-digit Indian mobile numbers starting with 6-9 (e.g. "9876543210")
 *   - 11-digit Indian numbers with leading 0 (e.g. "09876543210")
 *   - 12-digit Indian numbers starting with 91 (e.g. "919876543210")
 *   - "+91" followed by 10-digit Indian mobile number
 *   - Other valid international E.164 numbers starting with "+" (8-15 digits)
 * Returns E.164 string (e.g. "+919876543210") or null if invalid.
 */
export function normalizeIndianPhone(raw: string): string | null {
  if (typeof raw !== 'string') return null;
  const cleaned = raw.trim().replace(/[\s\-().]/g, '');
  if (!cleaned) return null;

  if (cleaned.startsWith('+91')) {
    const rest = cleaned.slice(3);
    if (/^[6-9]\d{9}$/.test(rest)) return `+91${rest}`;
    return null;
  }

  if (cleaned.startsWith('+')) {
    const digits = cleaned.slice(1);
    if (/^[1-9]\d{7,14}$/.test(digits)) return `+${digits}`;
    return null;
  }

  if (/^[6-9]\d{9}$/.test(cleaned)) {
    return `+91${cleaned}`;
  }

  if (/^0[6-9]\d{9}$/.test(cleaned)) {
    return `+91${cleaned.slice(1)}`;
  }

  if (/^91[6-9]\d{9}$/.test(cleaned)) {
    return `+${cleaned}`;
  }

  return null;
}

export function isValidPhone(raw: string): boolean {
  return normalizeIndianPhone(raw) !== null;
}

/**
 * Uppercases and collapses redundant whitespace in a license plate string.
 */
export function normalizePlate(raw: string): string {
  if (typeof raw !== 'string') return '';
  return raw.trim().toUpperCase().replace(/[^A-Z0-9 ]+/g, ' ').replace(/\s+/g, ' ').trim();
}

/**
 * Masks Indian license plates (including standard state codes and BH-series)
 * while preserving recognizability for a person standing near the vehicle.
 *
 * Examples:
 *   "KA 01 AB 1234" -> "KA 01 •• 1234"
 *   "KA01AB1234"    -> "KA 01 •• 1234"
 *   "MH 12 A 1234"  -> "MH 12 • 1234"
 *   "DL 1C AB 1234" -> "DL 1C •• 1234"
 *   "22 BH 1234 AB" -> "22 BH •••• AB"
 *   "22BH1234AB"    -> "22 BH •••• AB"
 */
export function maskPlate(raw: string): string {
  const normalized = normalizePlate(raw);
  if (!normalized) return '';

  const compact = normalized.replace(/\s+/g, '');

  // BH-series: YY BH NNNN XX (e.g. 22 BH 1234 AB)
  const bhMatch = compact.match(/^(\d{2})(BH)(\d{4})([A-Z]{1,2})$/);
  if (bhMatch) {
    const [, year, bh, , suffix] = bhMatch;
    return `${year} ${bh} •••• ${suffix}`;
  }

  // Spaced Indian plate (preserves Delhi-style RTO like "DL 1C AB 1234")
  const spacedStdMatch = normalized.match(/^([A-Z]{2})\s+(\d{1,2}[A-Z]?)\s+([A-Z]{1,3})\s+(\d{1,4})$/);
  if (spacedStdMatch) {
    const [, state, rto, series, digits] = spacedStdMatch;
    return `${state} ${rto} ${'•'.repeat(series.length)} ${digits.padStart(4, '0')}`;
  }

  // Compact standard Indian plate: SS DD S(S)(S) NNNN (e.g. KA01AB1234, MH12A1234)
  const stdMatch = compact.match(/^([A-Z]{2})(\d{2})([A-Z]{1,3})(\d{1,4})$/);
  if (stdMatch) {
    const [, state, rto, series, digits] = stdMatch;
    return `${state} ${rto} ${'•'.repeat(series.length)} ${digits.padStart(4, '0')}`;
  }

  // Compact Delhi-style Indian plate: DL 1C AB 1234 (1-digit RTO + optional letter)
  const dlMatch = compact.match(/^([A-Z]{2})(\d[A-Z]?)([A-Z]{1,3})(\d{1,4})$/);
  if (dlMatch) {
    const [, state, rto, series, digits] = dlMatch;
    return `${state} ${rto} ${'•'.repeat(series.length)} ${digits.padStart(4, '0')}`;
  }

  // Fallback for non-standard or partial plates: keep outer characters, mask middle.
  if (compact.length <= 4) {
    return '•'.repeat(compact.length);
  }
  const head = compact.slice(0, 2);
  const tail = compact.slice(-2);
  return `${head}${'•'.repeat(Math.min(compact.length - 4, 6))}${tail}`;
}

/**
 * Returns full normalized plate when showPlate is true, or masked plate when false.
 */
export function formatPlateForDisplay(plateText: string, showPlate: boolean): string {
  return formatPlateByVisibility(plateText, showPlate ? 'FULL' : 'MASKED');
}

/**
 * Formats a plate according to granular visibility mode:
 *   - "FULL": normalized uppercase plate
 *   - "MASKED": masked plate (e.g. "KA 01 •• 1234", "22 BH •••• AB")
 *   - "HIDDEN": empty string
 */
export function formatPlateByVisibility(
  plateText: string,
  visibility: 'HIDDEN' | 'MASKED' | 'FULL'
): string {
  if (visibility === 'HIDDEN') return '';
  const normalized = normalizePlate(plateText);
  if (!normalized) return '';
  return visibility === 'FULL' ? normalized : maskPlate(normalized);
}

export interface WhatsappContext {
  vehicleName?: string;
  plateText?: string;
  reason?: string;
  message?: string;
}

export function buildTelUrl(phoneE164: string): string {
  const normalized = normalizeIndianPhone(phoneE164);
  if (!normalized) return '';
  return `tel:${normalized}`;
}

export function buildWhatsappUrl(phoneE164: string, context: WhatsappContext = {}): string {
  const normalized = normalizeIndianPhone(phoneE164);
  if (!normalized) return '';
  const digits = normalized.slice(1); // wa.me requires country code without leading '+'

  const parts: string[] = ['Hi, I scanned your ParkPing QR sticker'];
  const vehicleBits: string[] = [];
  if (context.vehicleName?.trim()) vehicleBits.push(context.vehicleName.trim());
  if (context.plateText?.trim()) vehicleBits.push(`(${context.plateText.trim()})`);
  if (vehicleBits.length > 0) {
    parts[0] += ` on ${vehicleBits.join(' ')}`;
  }
  parts[0] += '.';

  if (context.reason?.trim()) {
    parts.push(`Reason: ${context.reason.trim()}.`);
  }
  if (context.message?.trim()) {
    parts.push(context.message.trim().slice(0, 240));
  }

  const text = encodeURIComponent(parts.join(' '));
  return `https://wa.me/${digits}?text=${text}`;
}

export interface ContactActionOptions {
  includePhone?: boolean;
  includeWhatsApp?: boolean;
}

/**
 * Builds { telUrl?, whatsappUrl? } strictly for enabled channels when valid numbers exist.
 * Disabled channels are omitted completely. Callers MUST enforce privacy mode / approval / expiry
 * checks before invoking.
 */
export function buildContactActions(
  phoneE164: string,
  whatsappE164: string,
  context: WhatsappContext = {},
  options: ContactActionOptions = {}
): ContactActions | undefined {
  const includePhone = options.includePhone ?? true;
  const includeWhatsApp = options.includeWhatsApp ?? true;
  const effectiveWa = whatsappE164 || phoneE164;

  const actions: ContactActions = {};
  if (includePhone && phoneE164) {
    const telUrl = buildTelUrl(phoneE164);
    if (telUrl) actions.telUrl = telUrl;
  }
  if (includeWhatsApp && effectiveWa) {
    const whatsappUrl = buildWhatsappUrl(effectiveWa, context);
    if (whatsappUrl) actions.whatsappUrl = whatsappUrl;
  }
  if (!actions.telUrl && !actions.whatsappUrl) return undefined;
  return actions;
}

export function bytesToBase64Url(bytes: Uint8Array): string {
  let binary = '';
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
}

/**
 * Generates a CSPRNG URL-safe identifier with an optional prefix.
 */
export function generateId(prefix = '', byteLength = 12): string {
  const bytes = new Uint8Array(byteLength);
  crypto.getRandomValues(bytes);
  const body = bytesToBase64Url(bytes);
  return prefix ? `${prefix}_${body}` : body;
}

/**
 * Generates a high-entropy CSPRNG bearer/session token (default 256 bits).
 */
export function generateToken(byteLength = 32): string {
  const bytes = new Uint8Array(byteLength);
  crypto.getRandomValues(bytes);
  return bytesToBase64Url(bytes);
}

/**
 * Generates a human-friendly recovery code (e.g. "PP-K7M4-X9P2-R3W8")
 * using CSPRNG and an unambiguous alphabet (no 0/O/1/I).
 */
export function generateRecoveryCode(): string {
  const random = new Uint8Array(12);
  crypto.getRandomValues(random);
  const chars = Array.from(random, (b) => RECOVERY_ALPHABET[b % RECOVERY_ALPHABET.length]);
  return `PP-${chars.slice(0, 4).join('')}-${chars.slice(4, 8).join('')}-${chars.slice(8, 12).join('')}`;
}

/**
 * Computes lowercase hex SHA-256 digest via Web Crypto.
 */
export async function sha256Hex(input: string): Promise<string> {
  const encoded = new TextEncoder().encode(input);
  const digest = await crypto.subtle.digest('SHA-256', encoded);
  const bytes = new Uint8Array(digest);
  let hex = '';
  for (let i = 0; i < bytes.length; i++) {
    hex += bytes[i].toString(16).padStart(2, '0');
  }
  return hex;
}

/**
 * Constant-time string comparison for fixed-length hex digests.
 */
export function timingSafeEqualHex(a: string, b: string): boolean {
  if (typeof a !== 'string' || typeof b !== 'string') return false;
  if (a.length !== b.length || a.length === 0) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}
