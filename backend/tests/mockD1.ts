import type {
  MessageRow,
  OwnerRow,
  RateLimitRow,
  SessionRow,
  StickerRow,
} from '../src/types.js';

/**
 * Minimal in-memory D1 mock supporting the exact SQL statements executed by src/index.ts.
 * Keeps tests zero-network, deterministic, and blazing fast.
 */
export class MockD1Database {
  public owners = new Map<string, OwnerRow>();
  public stickers = new Map<string, StickerRow>();
  public sessions = new Map<string, SessionRow>();
  public messages = new Map<string, MessageRow>();
  public rateLimits = new Map<string, RateLimitRow>();

  prepare(query: string): D1PreparedStatement {
    return new MockPreparedStatement(this, query, []);
  }

  async batch<T = unknown>(statements: D1PreparedStatement[]): Promise<D1Result<T>[]> {
    const results: D1Result<T>[] = [];
    for (const stmt of statements) {
      results.push(await stmt.run<T>());
    }
    return results;
  }

  async exec(_query: string): Promise<D1ExecResult> {
    return { count: 0, duration: 0 };
  }

  async dump(): Promise<ArrayBuffer> {
    return new ArrayBuffer(0);
  }

  withSession(): D1DatabaseSession {
    throw new Error('withSession not implemented in MockD1Database');
  }

  executeFirst<T>(query: string, params: unknown[]): T | null {
    const q = query.replace(/\s+/g, ' ').trim();

    if (q.startsWith('SELECT') && q.includes('FROM stickers WHERE id = ?')) {
      return (this.stickers.get(String(params[0])) ?? null) as T | null;
    }
    if (q.startsWith('SELECT') && q.includes('FROM sessions WHERE id = ?')) {
      return (this.sessions.get(String(params[0])) ?? null) as T | null;
    }
    if (q.startsWith('SELECT') && q.includes('FROM owners WHERE token_hash = ?')) {
      for (const owner of this.owners.values()) {
        if (owner.token_hash === params[0]) return owner as T;
      }
      return null;
    }
    if (q.startsWith('SELECT fcm_token FROM owners WHERE id = ?')) {
      const owner = this.owners.get(String(params[0]));
      return (owner ? { fcm_token: owner.fcm_token } : null) as T | null;
    }
    if (q.startsWith('SELECT display_name FROM owners WHERE id = ?')) {
      const owner = this.owners.get(String(params[0]));
      return (owner ? { display_name: owner.display_name } : null) as T | null;
    }
    if (q.startsWith('SELECT') && q.includes('FROM rate_limits WHERE bucket_key = ?')) {
      return (this.rateLimits.get(String(params[0])) ?? null) as T | null;
    }

    throw new Error(`Unsupported MockD1 first() query: ${q}`);
  }

  executeAll<T>(query: string, params: unknown[]): T[] {
    const q = query.replace(/\s+/g, ' ').trim();

    if (q.includes('FROM messages WHERE session_id = ?')) {
      return [...this.messages.values()]
        .filter((m) => m.session_id === params[0])
        .sort((a, b) => a.created_at - b.created_at) as T[];
    }
    if (q.includes('FROM stickers WHERE owner_id = ?')) {
      return [...this.stickers.values()]
        .filter((s) => s.owner_id === params[0])
        .sort((a, b) => b.created_at - a.created_at) as T[];
    }
    if (q.includes('FROM sessions s LEFT JOIN stickers st ON st.id = s.sticker_id WHERE s.owner_id = ?')) {
      return [...this.sessions.values()]
        .filter((s) => s.owner_id === params[0])
        .sort((a, b) => b.updated_at - a.updated_at)
        .map((s) => {
          const st = this.stickers.get(s.sticker_id);
          return {
            ...s,
            vehicle_name: st?.display_name ?? null,
            plate_text: st?.plate_text ?? null,
          };
        }) as T[];
    }
    if (q.includes('FROM sessions WHERE owner_id = ?')) {
      return [...this.sessions.values()]
        .filter((s) => s.owner_id === params[0])
        .sort((a, b) => b.updated_at - a.updated_at) as T[];
    }

    throw new Error(`Unsupported MockD1 all() query: ${q}`);
  }

  executeRun(query: string, params: unknown[]): void {
    const q = query.replace(/\s+/g, ' ').trim();

    if (q.startsWith('INSERT INTO owners')) {
      const [id, display_name, token_hash, recovery_code_hash, fcm_token, created_at, updated_at] =
        params;
      this.owners.set(String(id), {
        id: String(id),
        display_name: String(display_name),
        token_hash: String(token_hash),
        recovery_code_hash: String(recovery_code_hash),
        fcm_token: fcm_token === null ? null : String(fcm_token),
        created_at: Number(created_at),
        updated_at: Number(updated_at),
      });
      return;
    }

    if (q.startsWith('UPDATE owners SET fcm_token = ?')) {
      const [fcm_token, updated_at, id] = params;
      const owner = this.owners.get(String(id));
      if (owner) {
        owner.fcm_token = String(fcm_token);
        owner.updated_at = Number(updated_at);
      }
      return;
    }

    if (q.startsWith('INSERT INTO stickers')) {
      const [
        id,
        owner_id,
        display_name,
        plate_text,
        show_plate,
        vehicle_type,
        note,
        community_label,
        phone_e164,
        whatsapp_e164,
        emergency_phone_e164,
        owner_display_name,
        contact_mode,
        share_settings_json,
        status,
        created_at,
        updated_at,
      ] = params;
      this.stickers.set(String(id), {
        id: String(id),
        owner_id: String(owner_id),
        display_name: String(display_name),
        plate_text: String(plate_text),
        show_plate: Number(show_plate),
        vehicle_type: String(vehicle_type) as StickerRow['vehicle_type'],
        note: String(note),
        community_label: String(community_label),
        phone_e164: String(phone_e164),
        whatsapp_e164: String(whatsapp_e164),
        emergency_phone_e164: String(emergency_phone_e164),
        owner_display_name: String(owner_display_name),
        contact_mode: String(contact_mode) as StickerRow['contact_mode'],
        share_settings_json: String(share_settings_json),
        status: String(status) as StickerRow['status'],
        created_at: Number(created_at),
        updated_at: Number(updated_at),
      });
      return;
    }

    if (q.startsWith('UPDATE stickers SET')) {
      const [
        display_name,
        plate_text,
        show_plate,
        vehicle_type,
        note,
        community_label,
        phone_e164,
        whatsapp_e164,
        emergency_phone_e164,
        owner_display_name,
        contact_mode,
        share_settings_json,
        status,
        updated_at,
        id,
        owner_id,
      ] = params;
      const existing = this.stickers.get(String(id));
      if (existing && existing.owner_id === owner_id) {
        Object.assign(existing, {
          display_name: String(display_name),
          plate_text: String(plate_text),
          show_plate: Number(show_plate),
          vehicle_type: String(vehicle_type) as StickerRow['vehicle_type'],
          note: String(note),
          community_label: String(community_label),
          phone_e164: String(phone_e164),
          whatsapp_e164: String(whatsapp_e164),
          emergency_phone_e164: String(emergency_phone_e164),
          owner_display_name: String(owner_display_name),
          contact_mode: String(contact_mode) as StickerRow['contact_mode'],
          share_settings_json: String(share_settings_json),
          status: String(status) as StickerRow['status'],
          updated_at: Number(updated_at),
        });
      }
      return;
    }

    if (q.startsWith('DELETE FROM stickers WHERE id = ?')) {
      const [id, owner_id] = params;
      const existing = this.stickers.get(String(id));
      if (existing && existing.owner_id === owner_id) {
        this.stickers.delete(String(id));
        for (const [sid, s] of this.sessions.entries()) {
          if (s.sticker_id === id) {
            this.sessions.delete(sid);
            for (const [mid, m] of this.messages.entries()) {
              if (m.session_id === sid) this.messages.delete(mid);
            }
          }
        }
      }
      return;
    }

    if (q.startsWith('INSERT INTO sessions')) {
      const [
        id,
        sticker_id,
        owner_id,
        token_hash,
        alert_type,
        reason,
        urgency,
        scanner_name,
        callback_phone,
        call_request_state,
        created_at,
        updated_at,
      ] = params;
      this.sessions.set(String(id), {
        id: String(id),
        sticker_id: String(sticker_id),
        owner_id: String(owner_id),
        token_hash: String(token_hash),
        alert_type: String(alert_type) as SessionRow['alert_type'],
        reason: String(reason),
        urgency: String(urgency) as SessionRow['urgency'],
        scanner_name: String(scanner_name),
        callback_phone: String(callback_phone),
        status: 'OPEN',
        call_request_state: String(call_request_state) as SessionRow['call_request_state'],
        grant_expires_at: null,
        created_at: Number(created_at),
        updated_at: Number(updated_at),
      });
      return;
    }

    if (q.startsWith('UPDATE sessions SET updated_at = ? WHERE id = ?')) {
      const [updated_at, id] = params;
      const session = this.sessions.get(String(id));
      if (session) session.updated_at = Number(updated_at);
      return;
    }

    if (q.includes("SET call_request_state = 'PENDING'")) {
      const [updated_at, id] = params;
      const session = this.sessions.get(String(id));
      if (session) {
        session.call_request_state = 'PENDING';
        session.grant_expires_at = null;
        session.updated_at = Number(updated_at);
      }
      return;
    }

    if (q.includes("SET call_request_state = 'APPROVED'")) {
      const [grant_expires_at, updated_at, id] = params;
      const session = this.sessions.get(String(id));
      if (session) {
        session.call_request_state = 'APPROVED';
        session.grant_expires_at = Number(grant_expires_at);
        session.updated_at = Number(updated_at);
      }
      return;
    }

    if (q.includes("SET call_request_state = 'DENIED'")) {
      const [updated_at, id] = params;
      const session = this.sessions.get(String(id));
      if (session) {
        session.call_request_state = 'DENIED';
        session.grant_expires_at = null;
        session.updated_at = Number(updated_at);
      }
      return;
    }

    if (q.includes("SET status = 'BLOCKED'")) {
      const [updated_at, id] = params;
      const session = this.sessions.get(String(id));
      if (session) {
        session.status = 'BLOCKED';
        session.call_request_state = 'DENIED';
        session.grant_expires_at = null;
        session.updated_at = Number(updated_at);
      }
      return;
    }

    if (q.startsWith('INSERT INTO messages')) {
      let sender: MessageRow['sender'];
      let id: unknown;
      let session_id: unknown;
      let text: unknown;
      let created_at: unknown;
      if (q.includes("'SCANNER'")) {
        [id, session_id, text, created_at] = params;
        sender = 'SCANNER';
      } else if (q.includes("'OWNER'")) {
        [id, session_id, text, created_at] = params;
        sender = 'OWNER';
      } else if (q.includes("'SYSTEM'")) {
        [id, session_id, text, created_at] = params;
        sender = 'SYSTEM';
      } else {
        [id, session_id, sender, text, created_at] = params as [
          unknown,
          unknown,
          MessageRow['sender'],
          unknown,
          unknown,
        ];
      }
      this.messages.set(String(id), {
        id: String(id),
        session_id: String(session_id),
        sender,
        text: String(text),
        created_at: Number(created_at),
      });
      return;
    }

    if (q.startsWith('INSERT INTO rate_limits')) {
      const [bucket_key, window_start, count, updated_at] = params;
      this.rateLimits.set(String(bucket_key), {
        bucket_key: String(bucket_key),
        window_start: Number(window_start),
        count: Number(count),
        updated_at: Number(updated_at),
      });
      return;
    }

    if (q.startsWith('DELETE FROM rate_limits WHERE window_start < ?')) {
      const cutoff = Number(params[0]);
      for (const [k, row] of this.rateLimits.entries()) {
        if (row.window_start < cutoff) this.rateLimits.delete(k);
      }
      return;
    }

    throw new Error(`Unsupported MockD1 run() query: ${q}`);
  }
}

class MockPreparedStatement implements D1PreparedStatement {
  constructor(
    private readonly db: MockD1Database,
    private readonly query: string,
    private readonly params: unknown[]
  ) {}

  bind(...values: unknown[]): D1PreparedStatement {
    return new MockPreparedStatement(this.db, this.query, values);
  }

  async first<T = unknown>(colName?: string): Promise<T | null> {
    const row = this.db.executeFirst<Record<string, unknown>>(this.query, this.params);
    if (!row) return null;
    if (colName) return (row[colName] ?? null) as T | null;
    return row as T;
  }

  async all<T = Record<string, unknown>>(): Promise<D1Result<T>> {
    const results = this.db.executeAll<T>(this.query, this.params);
    return {
      results,
      success: true,
      meta: {
        duration: 0,
        size_after: 0,
        rows_read: results.length,
        rows_written: 0,
        last_row_id: 0,
        changed_db: false,
        changes: 0,
      },
    };
  }

  async run<T = Record<string, unknown>>(): Promise<D1Result<T>> {
    this.db.executeRun(this.query, this.params);
    return {
      results: [],
      success: true,
      meta: {
        duration: 0,
        size_after: 0,
        rows_read: 0,
        rows_written: 1,
        last_row_id: 0,
        changed_db: true,
        changes: 1,
      },
    };
  }

  async raw<T = unknown[]>(options: { columnNames: true }): Promise<[string[], ...T[]]>;
  async raw<T = unknown[]>(options?: { columnNames?: false }): Promise<T[]>;
  async raw<T = unknown[]>(
    options?: { columnNames?: boolean }
  ): Promise<[string[], ...T[]] | T[]> {
    if (options?.columnNames) return [[]];
    return [];
  }
}

export function createMockExecutionContext(): {
  ctx: ExecutionContext;
  waitUntilPromises: Promise<unknown>[];
} {
  const waitUntilPromises: Promise<unknown>[] = [];
  const ctx = {
    waitUntil(promise: Promise<unknown>) {
      waitUntilPromises.push(promise);
    },
    passThroughOnException() {},
    props: {},
  } as unknown as ExecutionContext;
  return { ctx, waitUntilPromises };
}
