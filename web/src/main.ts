import './styles.css';
import { ApiError, DemoApiClient, HttpApiClient, resolveApiBaseUrl, type IParkPingClient } from './api.ts';
import { brandLogoSvg, icons, vehicleIconSvg } from './icons.ts';
import {
  QUICK_FOLLOWUPS,
  type AlertMessage,
  type CallRequestState,
  type ChannelVisibility,
  type ContactMode,
  type DirectActions,
  type PlateVisibility,
  type ShareSettings,
  type StickerInfo,
  type StickerStatus,
} from './types.ts';
import {
  appendWhatsappReason,
  clearSavedSession,
  escapeHtml,
  formatCountdown,
  formatStatusLabel,
  formatTime,
  isGrantActive,
  isUrgentReason,
  loadSavedSession,
  normalizeIndianPhone,
  parseRoute,
  resolveShareSettings,
  saveSession,
} from './utils.ts';

type ActiveTab = 'callback' | 'chat';

interface AppState {
  routeStickerId: string | null;
  isDemo: boolean;
  demoDrawerOpen: boolean;
  loading: boolean;
  error: string | null;
  sticker: StickerInfo | null;

  activeTab: ActiveTab;
  selectedReason: string;
  callbackPhoneRaw: string;
  scannerName: string;
  noteText: string;
  honeypot: string;
  phoneError: string | null;
  formError: string | null;
  submitting: boolean;

  sessionId: string | null;
  sessionToken: string | null;
  sessionReason: string;
  sessionCallbackPhone: string | null;
  sessionStatus: string;
  callRequestState: CallRequestState;
  grantExpiresAt: string | number | null;
  approvedActions: DirectActions | null;
  messages: AlertMessage[];
  lastReadMessageCount: number;
  callbackSubmitted: boolean;

  chatDraft: string;
  chatSending: boolean;
  chatError: string | null;
  requestingCall: boolean;

  toast: string | null;
}

const route = parseRoute(window.location.pathname, window.location.search);
const client: IParkPingClient = route.isDemo
  ? new DemoApiClient({ contactMode: route.demoMode, status: route.demoStatus })
  : new HttpApiClient(resolveApiBaseUrl(route.apiBaseOverride));

const state: AppState = {
  routeStickerId: route.stickerId,
  isDemo: route.isDemo,
  demoDrawerOpen: false,
  loading: Boolean(route.stickerId),
  error: null,
  sticker: null,

  activeTab: 'callback',
  selectedReason: 'Blocking exit',
  callbackPhoneRaw: '',
  scannerName: '',
  noteText: '',
  honeypot: '',
  phoneError: null,
  formError: null,
  submitting: false,

  sessionId: null,
  sessionToken: null,
  sessionReason: '',
  sessionCallbackPhone: null,
  sessionStatus: 'OPEN',
  callRequestState: 'NONE',
  grantExpiresAt: null,
  approvedActions: null,
  messages: [],
  lastReadMessageCount: 0,
  callbackSubmitted: false,

  chatDraft: '',
  chatSending: false,
  chatError: null,
  requestingCall: false,

  toast: null,
};

let pollTimer: ReturnType<typeof setTimeout> | null = null;
let countdownTimer: ReturnType<typeof setInterval> | null = null;
let toastTimer: ReturnType<typeof setTimeout> | null = null;
let hiddenBackoffMs = 3000;
let pollingInFlight = false;

const root = document.getElementById('app')!;

function currentShareSettings(sticker: StickerInfo): ShareSettings {
  return resolveShareSettings(sticker);
}

function syncActiveTabToSettings(sticker: StickerInfo): void {
  const s = currentShareSettings(sticker);
  if (state.activeTab === 'callback' && !s.allowCallbackRequest && s.allowLiveChat) {
    state.activeTab = 'chat';
  } else if (state.activeTab === 'chat' && !s.allowLiveChat && s.allowCallbackRequest) {
    state.activeTab = 'callback';
  }
}

function showToast(message: string): void {
  state.toast = message;
  if (toastTimer) clearTimeout(toastTimer);
  renderToastOnly();
  toastTimer = setTimeout(() => {
    state.toast = null;
    renderToastOnly();
  }, 3200);
}

function renderToastOnly(): void {
  const existing = document.getElementById('parkping-toast');
  if (state.toast) {
    if (existing) {
      existing.textContent = state.toast;
    } else {
      const el = document.createElement('div');
      el.id = 'parkping-toast';
      el.className = 'toast';
      el.setAttribute('role', 'status');
      el.textContent = state.toast;
      document.body.appendChild(el);
    }
  } else if (existing) {
    existing.remove();
  }
}

function unreadOwnerCount(): number {
  if (state.activeTab === 'chat') return 0;
  return state.messages
    .slice(state.lastReadMessageCount)
    .filter((m) => m.sender === 'OWNER').length;
}

function stopPolling(): void {
  if (pollTimer) {
    clearTimeout(pollTimer);
    pollTimer = null;
  }
}

function stopCountdown(): void {
  if (countdownTimer) {
    clearInterval(countdownTimer);
    countdownTimer = null;
  }
}

function ensureCountdown(): void {
  if (
    state.callRequestState === 'APPROVED' &&
    state.grantExpiresAt &&
    isGrantActive(state.grantExpiresAt)
  ) {
    if (!countdownTimer) {
      countdownTimer = setInterval(() => {
        const el = document.getElementById('grant-countdown');
        if (!isGrantActive(state.grantExpiresAt)) {
          stopCountdown();
          state.approvedActions = null;
          render();
          return;
        }
        if (el) {
          const text = formatCountdown(state.grantExpiresAt);
          if (text) el.textContent = `Expires in ${text}`;
        }
      }, 1000);
    }
  } else {
    stopCountdown();
  }
}

function scheduleNextPoll(immediate = false): void {
  stopPolling();
  if (!state.sessionId || !state.sessionToken) return;

  const isVisible = document.visibilityState === 'visible';
  if (isVisible) {
    hiddenBackoffMs = 3000;
  } else {
    hiddenBackoffMs = Math.min(hiddenBackoffMs * 2, 24000);
  }

  const delay = immediate ? 0 : hiddenBackoffMs;
  pollTimer = setTimeout(async () => {
    await refreshSession();
    scheduleNextPoll(false);
  }, delay);
}

async function refreshSession(): Promise<void> {
  if (!state.sessionId || !state.sessionToken || pollingInFlight) return;
  pollingInFlight = true;
  try {
    const prevCallState = state.callRequestState;
    const prevMsgCount = state.messages.length;
    const session = await client.getSession(state.sessionId, state.sessionToken);

    state.sessionStatus = session.status;
    state.callRequestState = session.callRequestState;
    state.grantExpiresAt = session.grantExpiresAt ?? null;
    state.approvedActions = session.approvedActions ?? null;
    if (session.callbackPhone) state.sessionCallbackPhone = session.callbackPhone;
    state.messages = session.messages;

    if (state.activeTab === 'chat') {
      state.lastReadMessageCount = state.messages.length;
    }

    ensureCountdown();

    const gotNewMessage = session.messages.length > prevMsgCount;
    const callStateChanged = session.callRequestState !== prevCallState;

    if (callStateChanged && session.callRequestState === 'APPROVED') {
      showToast('Owner approved contact access!');
    } else if (callStateChanged && session.callRequestState === 'DENIED') {
      showToast('Owner prefers Callback or Chat for this vehicle.');
    } else if (gotNewMessage && state.activeTab !== 'chat') {
      const latestOwner = [...session.messages].reverse().find((m) => m.sender === 'OWNER');
      if (latestOwner) showToast('Owner replied in Live Chat');
    }

    if (gotNewMessage || callStateChanged) {
      const activeId = document.activeElement?.id;
      const shouldPreserveChatFocus = activeId === 'chat-input';
      const selStart =
        shouldPreserveChatFocus && document.activeElement instanceof HTMLTextAreaElement
          ? document.activeElement.selectionStart
          : null;

      render();
      if (gotNewMessage && state.activeTab === 'chat') {
        scrollChatToBottom();
      }
      if (shouldPreserveChatFocus) {
        const input = document.getElementById('chat-input') as HTMLTextAreaElement | null;
        if (input) {
          input.focus();
          if (selStart !== null) input.setSelectionRange(selStart, selStart);
        }
      }
    }
  } catch (err) {
    if (err instanceof ApiError && (err.status === 401 || err.status === 403 || err.status === 404)) {
      stopPolling();
      if (state.routeStickerId && !state.isDemo) {
        clearSavedSession(state.routeStickerId);
      }
      state.sessionId = null;
      state.sessionToken = null;
      state.callbackSubmitted = false;
      state.approvedActions = null;
      state.callRequestState = 'NONE';
      render();
    }
  } finally {
    pollingInFlight = false;
  }
}

document.addEventListener('visibilitychange', () => {
  if (document.visibilityState === 'visible' && state.sessionId && state.sessionToken) {
    hiddenBackoffMs = 3000;
    scheduleNextPoll(true);
  }
});

async function loadSticker(): Promise<void> {
  if (!state.routeStickerId) {
    state.loading = false;
    render();
    return;
  }

  state.loading = true;
  state.error = null;
  render();

  try {
    const sticker = await client.getSticker(state.routeStickerId);
    if (!Array.isArray(sticker.quickReasons) || sticker.quickReasons.length === 0) {
      sticker.quickReasons = ['Blocking exit', 'Lights on', 'Towing / Emergency', 'Window open', 'Minor scratch', 'Other'];
    }
    state.sticker = sticker;
    state.selectedReason = sticker.quickReasons[0] || 'Blocking exit';
    syncActiveTabToSettings(sticker);

    const titleName =
      currentShareSettings(sticker).showVehicleName && sticker.displayName
        ? sticker.displayName
        : 'Parked Vehicle';
    document.title = `${titleName} — ParkPing`;

    if (!state.isDemo) {
      const saved = loadSavedSession(sticker.stickerId);
      if (saved) {
        state.sessionId = saved.sessionId;
        state.sessionToken = saved.sessionToken;
        state.sessionReason = saved.reason;
        state.sessionCallbackPhone = saved.callbackPhone ?? null;
        state.callbackSubmitted = saved.alertType === 'CALLBACK_REQUEST';
        if (saved.alertType === 'MESSAGE') state.activeTab = 'chat';
        syncActiveTabToSettings(sticker);
        await refreshSession();
        scheduleNextPoll(false);
      }
    }
  } catch (err) {
    state.error =
      err instanceof Error ? err.message : 'Unable to load this ParkPing sticker right now.';
  } finally {
    state.loading = false;
    render();
  }
}

function renderTopBar(): string {
  return `
    <header class="topbar">
      <a class="brand" href="/" style="text-decoration:none;color:inherit;" aria-label="ParkPing Home">
        ${brandLogoSvg()}
        <span>ParkPing</span>
      </a>
      <div class="privacy-tag" title="Both phone numbers stay protected">
        ${icons.shield}
        <span>Private &amp; Free</span>
      </div>
    </header>
  `;
}

function renderDemoSwitch(key: keyof ShareSettings, label: string, on: boolean): string {
  return `
    <div class="demo-share-row">
      <span>${label}</span>
      <button type="button" class="demo-switch ${on ? 'on' : ''}" data-share-toggle="${key}" aria-pressed="${on}">
        ${on ? 'ON' : 'OFF'}
      </button>
    </div>
  `;
}

function renderDemoSeg<T extends string>(
  key: keyof ShareSettings,
  label: string,
  current: T,
  options: { value: T; label: string }[]
): string {
  return `
    <div class="demo-share-row">
      <span>${label}</span>
      <div class="demo-seg">
        ${options
          .map(
            (o) =>
              `<button type="button" class="${current === o.value ? 'active' : ''}" data-share-key="${key}" data-share-val="${o.value}">${o.label}</button>`
          )
          .join('')}
      </div>
    </div>
  `;
}

function renderDemoBar(): string {
  if (!state.isDemo || !state.sticker) return '';
  const s = currentShareSettings(state.sticker);
  const modes: { id: ContactMode; label: string }[] = [
    { id: 'ASK_FIRST', label: 'Ask-First' },
    { id: 'DIRECT', label: 'Direct' },
    { id: 'PRIVATE', label: 'Private' },
  ];
  const statuses: { id: StickerStatus; label: string }[] = [
    { id: 'ACTIVE', label: 'Active' },
    { id: 'PAUSED', label: 'Paused' },
  ];

  const chanOpts: { value: ChannelVisibility; label: string }[] = [
    { value: 'HIDDEN', label: 'Off' },
    { value: 'ASK_FIRST', label: 'Ask' },
    { value: 'DIRECT', label: 'Direct' },
  ];
  const plateOpts: { value: PlateVisibility; label: string }[] = [
    { value: 'HIDDEN', label: 'Hide' },
    { value: 'MASKED', label: 'Mask' },
    { value: 'FULL', label: 'Full' },
  ];

  return `
    <section class="demo-bar" aria-label="Demo mode controls">
      <div class="demo-bar-top">
        <span class="demo-label">${icons.spark} Interactive Demo Mode</span>
        <button type="button" class="demo-reset" id="demo-reset-btn">
          ${icons.refresh} Reset
        </button>
      </div>
      <div class="demo-controls">
        ${modes
          .map(
            (m) =>
              `<button type="button" class="demo-chip ${state.sticker!.contactMode === m.id ? 'active' : ''}" data-demo-mode="${m.id}">${m.label}</button>`
          )
          .join('')}
        ${statuses
          .map(
            (st) =>
              `<button type="button" class="demo-chip ${state.sticker!.status === st.id ? 'active' : ''}" data-demo-status="${st.id}">${st.label}</button>`
          )
          .join('')}
      </div>
      <button type="button" class="demo-share-toggle" id="demo-share-toggle-btn" aria-expanded="${state.demoDrawerOpen}">
        <span class="demo-share-toggle-left">${icons.sliders} Demo: Owner Share Settings</span>
        <span class="chev">${icons.chevronDown}</span>
      </button>
      ${
        state.demoDrawerOpen
          ? `<div class="demo-share-panel">
              ${renderDemoSwitch('showOwnerName', 'Owner name', s.showOwnerName)}
              ${renderDemoSwitch('showVehicleName', 'Vehicle name', s.showVehicleName)}
              ${renderDemoSeg('showPlate', 'Number plate', s.showPlate, plateOpts)}
              ${renderDemoSwitch('showNote', 'Parking note', s.showNote)}
              ${renderDemoSwitch('showCommunityLabel', 'Community footer', s.showCommunityLabel)}
              ${renderDemoSwitch('allowCallbackRequest', 'Callback tab', s.allowCallbackRequest)}
              ${renderDemoSwitch('allowLiveChat', 'Live chat tab', s.allowLiveChat)}
              ${renderDemoSeg('showPhoneCall', 'Normal Call', s.showPhoneCall, chanOpts)}
              ${renderDemoSeg('showWhatsApp', 'WhatsApp', s.showWhatsApp, chanOpts)}
              ${renderDemoSeg('showEmergencyContact', 'Emergency Call', s.showEmergencyContact, [
                { value: 'HIDDEN', label: 'Off' },
                { value: 'DIRECT', label: 'Direct' },
              ])}
            </div>`
          : ''
      }
    </section>
  `;
}

function renderFooter(): string {
  return `
    <footer class="footer">
      <strong>Powered by ParkPing</strong> &bull; Free community tool &bull; No app needed &bull; Your details stay private<br />
      <span>Built by <strong>Ankit Chauhan</strong></span>
    </footer>
  `;
}

function renderVehicleCard(sticker: StickerInfo): string {
  const s = currentShareSettings(sticker);
  const statusClass = sticker.status.toLowerCase();
  const statusLabel = formatStatusLabel(sticker.status);

  const vehicleHeading =
    s.showVehicleName && sticker.displayName ? sticker.displayName : 'Parked Vehicle';

  const ownerRow =
    s.showOwnerName && sticker.ownerDisplayName
      ? `<div class="owner-row">${icons.user}<span>${escapeHtml(sticker.ownerDisplayName)}</span></div>`
      : '';

  const showPlatePill = s.showPlate !== 'HIDDEN' && Boolean(sticker.plateText);
  const plateBlock = showPlatePill
    ? `<div class="plate-pill" aria-label="Vehicle plate ${escapeHtml(sticker.plateText || '')}">
         <span class="plate-ind">IND</span>
         <span class="plate-num">${escapeHtml(sticker.plateText || '')}</span>
       </div>`
    : `<div class="plate-hidden-chip">${icons.lock} Plate hidden for privacy</div>`;

  const noteBlock =
    s.showNote && sticker.note
      ? `<p class="vehicle-note">${escapeHtml(sticker.note)}</p>`
      : '';

  const communityBlock =
    s.showCommunityLabel && sticker.communityLabel
      ? `<div class="community-row">${icons.pin}<span>${escapeHtml(sticker.communityLabel)}</span></div>`
      : '';

  return `
    <section class="card vehicle-card" aria-label="Vehicle details">
      <div class="vehicle-top">
        <div class="vehicle-avatar" aria-hidden="true">
          ${vehicleIconSvg(sticker.vehicleType)}
        </div>
        <div class="vehicle-meta">
          <div class="vehicle-title-row">
            <h1 class="vehicle-name">${escapeHtml(vehicleHeading)}</h1>
            <span class="status-pill ${statusClass}">
              <span class="pulse-dot" aria-hidden="true"></span>
              ${escapeHtml(statusLabel)}
            </span>
          </div>
          ${ownerRow}
          <div class="plate-row">
            ${plateBlock}
          </div>
        </div>
      </div>
      ${noteBlock}
      ${communityBlock}
    </section>
  `;
}

function renderReasonChips(sticker: StickerInfo): string {
  return `
    <div class="chip-grid" role="radiogroup" aria-label="Select reason">
      ${sticker.quickReasons
        .map((reason) => {
          const selected = state.selectedReason === reason;
          const urgent = isUrgentReason(reason);
          return `<button
            type="button"
            role="radio"
            aria-checked="${selected ? 'true' : 'false'}"
            class="reason-chip ${selected ? 'selected' : ''} ${urgent ? 'urgent' : ''}"
            data-reason="${escapeHtml(reason)}"
          >${urgent ? icons.alert : ''}${escapeHtml(reason)}</button>`;
        })
        .join('')}
    </div>
  `;
}

function renderCallbackTab(sticker: StickerInfo): string {
  const s = currentShareSettings(sticker);
  if (state.callbackSubmitted && state.sessionId) {
    const ownerReply = [...state.messages].reverse().find((m) => m.sender === 'OWNER');
    return `
      <div class="ring-confirm" role="status" aria-live="polite">
        <div class="ring-badge">${icons.phoneRing}</div>
        <h2 class="ring-title">Owner’s phone is ringing now!</h2>
        <p class="ring-sub">
          ${
            ownerReply
              ? 'The owner saw your alert and just replied below.'
              : 'Your callback request has been sent. Please stay near the vehicle for a moment.'
          }
        </p>
        <div class="ring-summary">
          <div class="ring-summary-row">
            <span>Reason</span>
            <strong>${escapeHtml(state.sessionReason || state.selectedReason)}</strong>
          </div>
          ${
            state.sessionCallbackPhone
              ? `<div class="ring-summary-row">
                   <span>Callback number</span>
                   <strong>${escapeHtml(state.sessionCallbackPhone)}</strong>
                 </div>`
              : ''
          }
          <div class="ring-summary-row">
            <span>Status</span>
            <strong>${ownerReply ? 'Owner responded' : 'Alert delivered'}</strong>
          </div>
        </div>
        ${
          ownerReply
            ? `<div class="ring-reply-preview">
                 <strong>Owner replied • ${escapeHtml(formatTime(ownerReply.createdAt))}</strong>
                 ${escapeHtml(ownerReply.text)}
               </div>`
            : ''
        }
        <div class="ring-actions">
          ${
            s.allowLiveChat
              ? `<button type="button" class="btn-primary" id="goto-chat-btn">
                   ${icons.chat}
                   <span>${ownerReply ? 'Open Live Chat & Reply' : 'Open Live Chat'}</span>
                 </button>`
              : ''
          }
          <button type="button" class="btn-secondary" id="new-callback-btn">
            Send another alert
          </button>
        </div>
      </div>
    `;
  }

  return `
    <form id="callback-form" class="tab-panel" novalidate>
      <div class="field-group">
        <span class="field-label">What happened?</span>
        ${renderReasonChips(sticker)}
      </div>

      <div class="field-group">
        <label class="field-label" for="callback-phone">
          <span>Your mobile number</span>
          <span class="optional-tag">Shared only with owner</span>
        </label>
        <div class="phone-wrap ${state.phoneError ? 'invalid' : ''}">
          <span class="phone-prefix" aria-hidden="true">🇮🇳 +91</span>
          <input
            id="callback-phone"
            name="callbackPhone"
            class="phone-input"
            type="tel"
            inputmode="numeric"
            autocomplete="tel-national"
            placeholder="98765 43210"
            maxlength="14"
            value="${escapeHtml(state.callbackPhoneRaw)}"
            aria-invalid="${state.phoneError ? 'true' : 'false'}"
            required
          />
        </div>
        ${
          state.phoneError
            ? `<p class="field-error" role="alert">${escapeHtml(state.phoneError)}</p>`
            : `<p class="field-hint">Owner gets a high-priority ring and can tap once to call you back.</p>`
        }
      </div>

      <div class="field-group">
        <label class="field-label" for="scanner-name">
          <span>Your name</span>
          <span class="optional-tag">Optional</span>
        </label>
        <input
          id="scanner-name"
          name="scannerName"
          class="text-input"
          type="text"
          maxlength="40"
          placeholder="e.g., Security Guard / Rahul"
          value="${escapeHtml(state.scannerName)}"
        />
      </div>

      <div class="field-group">
        <label class="field-label" for="callback-note">
          <span>Quick note</span>
          <span class="optional-tag">Optional</span>
        </label>
        <textarea
          id="callback-note"
          name="note"
          class="text-area"
          rows="2"
          maxlength="280"
          placeholder="e.g., Blocking the white Swift near Gate 2"
        >${escapeHtml(state.noteText)}</textarea>
      </div>

      <!-- Hidden honeypot input for spam prevention -->
      <div class="hp-field" aria-hidden="true">
        <label for="website-hp">Website</label>
        <input
          id="website-hp"
          name="website"
          type="text"
          tabindex="-1"
          autocomplete="off"
          value="${escapeHtml(state.honeypot)}"
        />
      </div>

      ${
        state.formError
          ? `<div class="inline-alert" role="alert">${icons.alert}<span>${escapeHtml(state.formError)}</span></div>`
          : ''
      }

      <button type="submit" class="btn-primary" id="callback-submit-btn" ${state.submitting ? 'disabled' : ''}>
        ${
          state.submitting
            ? `<span class="spinner" aria-hidden="true"></span><span>Ringing owner…</span>`
            : `<span>Request Callback</span>${icons.arrowRight}`
        }
      </button>
    </form>
  `;
}

function renderChatTab(sticker: StickerInfo): string {
  if (!state.sessionId) {
    return `
      <form id="chat-start-form" class="tab-panel" novalidate>
        <div class="chat-header-bar">
          <span class="chat-live-indicator"><span class="pulse-dot" style="background:var(--emerald)"></span>Anonymous live chat</span>
          <span>No number needed</span>
        </div>

        <div class="field-group">
          <span class="field-label">Quick reason</span>
          ${renderReasonChips(sticker)}
        </div>

        <div class="field-group">
          <label class="field-label" for="chat-start-input">
            <span>Message to owner</span>
          </label>
          <textarea
            id="chat-start-input"
            class="text-area"
            rows="3"
            maxlength="400"
            placeholder="Hi, could you please move your car? I need to exit."
          >${escapeHtml(state.chatDraft)}</textarea>
        </div>

        <!-- Hidden honeypot input for spam prevention -->
        <div class="hp-field" aria-hidden="true">
          <label for="website-hp-chat">Website</label>
          <input
            id="website-hp-chat"
            name="website"
            type="text"
            tabindex="-1"
            autocomplete="off"
            value="${escapeHtml(state.honeypot)}"
          />
        </div>

        ${
          state.chatError
            ? `<div class="inline-alert" role="alert">${icons.alert}<span>${escapeHtml(state.chatError)}</span></div>`
            : ''
        }

        <button type="submit" class="btn-primary" ${state.chatSending ? 'disabled' : ''}>
          ${
            state.chatSending
              ? `<span class="spinner" aria-hidden="true"></span><span>Alerting owner…</span>`
              : `${icons.chat}<span>Start Anonymous Chat</span>`
          }
        </button>
      </form>
    `;
  }

  const bubbles = state.messages
    .map((m) => {
      const roleClass = m.sender.toLowerCase();
      if (m.sender === 'SYSTEM') {
        return `
          <div class="chat-bubble-row system">
            <div class="chat-bubble">${escapeHtml(m.text)}</div>
          </div>
        `;
      }
      const senderLabel = m.sender === 'OWNER' ? 'Car Owner' : 'You';
      return `
        <div class="chat-bubble-row ${roleClass}">
          <span class="chat-sender">${senderLabel}</span>
          <div class="chat-bubble">${escapeHtml(m.text)}</div>
          <span class="chat-time">${escapeHtml(formatTime(m.createdAt))}</span>
        </div>
      `;
    })
    .join('');

  return `
    <div class="tab-panel">
      <div class="chat-header-bar">
        <span class="chat-live-indicator">
          <span class="pulse-dot" style="background:var(--emerald)"></span>
          Live chat &bull; Updates every 3s
        </span>
        <span>${escapeHtml(state.sessionReason || state.selectedReason)}</span>
      </div>

      <div class="chat-stream" id="chat-stream" aria-live="polite">
        ${bubbles || `<div class="chat-bubble-row system"><div class="chat-bubble">Alert sent! Owner replies will appear right here.</div></div>`}
      </div>

      <div class="followup-strip" aria-label="Quick replies">
        ${QUICK_FOLLOWUPS.map(
          (text) =>
            `<button type="button" class="followup-chip" data-followup="${escapeHtml(text)}">${escapeHtml(text)}</button>`
        ).join('')}
      </div>

      ${
        state.chatError
          ? `<div class="inline-alert" role="alert">${icons.alert}<span>${escapeHtml(state.chatError)}</span></div>`
          : ''
      }

      <form id="chat-reply-form" class="chat-composer" novalidate>
        <label class="sr-only" for="chat-input">Type a message</label>
        <textarea
          id="chat-input"
          class="chat-input"
          rows="1"
          maxlength="400"
          placeholder="Write a quick reply…"
        >${escapeHtml(state.chatDraft)}</textarea>
        <button type="submit" class="chat-send-btn" aria-label="Send message" ${state.chatSending ? 'disabled' : ''}>
          ${state.chatSending ? `<span class="spinner" aria-hidden="true"></span>` : icons.send}
        </button>
      </form>
    </div>
  `;
}

function renderActionCard(sticker: StickerInfo): string {
  const s = currentShareSettings(sticker);
  const unread = unreadOwnerCount();

  if (s.allowCallbackRequest && s.allowLiveChat) {
    return `
      <section class="card action-card" aria-label="Contact options">
        <div class="tabs" role="tablist" aria-label="Contact method">
          <button
            type="button"
            role="tab"
            id="tab-callback"
            aria-selected="${state.activeTab === 'callback' ? 'true' : 'false'}"
            class="tab-btn ${state.activeTab === 'callback' ? 'active' : ''}"
            data-tab="callback"
          >
            ${icons.phoneCallback}
            <span>Request Callback</span>
          </button>
          <button
            type="button"
            role="tab"
            id="tab-chat"
            aria-selected="${state.activeTab === 'chat' ? 'true' : 'false'}"
            class="tab-btn ${state.activeTab === 'chat' ? 'active' : ''}"
            data-tab="chat"
          >
            ${icons.chat}
            <span>Chat Here</span>
            ${unread > 0 ? `<span class="tab-badge" aria-label="${unread} new replies">${unread}</span>` : ''}
          </button>
        </div>
        <div role="tabpanel" aria-labelledby="${state.activeTab === 'callback' ? 'tab-callback' : 'tab-chat'}">
          ${state.activeTab === 'callback' ? renderCallbackTab(sticker) : renderChatTab(sticker)}
        </div>
      </section>
    `;
  }

  if (s.allowCallbackRequest) {
    return `
      <section class="card action-card" aria-label="Request callback">
        <div class="single-panel-head">
          ${icons.phoneCallback}
          <span>Request Callback</span>
        </div>
        ${renderCallbackTab(sticker)}
      </section>
    `;
  }

  if (s.allowLiveChat) {
    return `
      <section class="card action-card" aria-label="Live anonymous chat">
        <div class="single-panel-head">
          ${icons.chat}
          <span>Chat Here</span>
        </div>
        ${renderChatTab(sticker)}
      </section>
    `;
  }

  const hasOtherChannel =
    s.showPhoneCall !== 'HIDDEN' ||
    s.showWhatsApp !== 'HIDDEN' ||
    Boolean(sticker.emergencyTelUrl);

  return `
    <section class="card no-tabs-notice" role="status">
      <div class="private-icon" style="background:var(--primary-soft);border-color:var(--primary-border);color:var(--primary);">
        ${icons.phoneCallback}
      </div>
      <strong>${hasOtherChannel ? 'Use the contact buttons below' : 'Messaging is turned off'}</strong>
      <span>
        ${
          hasOtherChannel
            ? 'This owner turned off Callback & Chat forms and prefers direct options below.'
            : 'This owner has temporarily disabled all public contact channels on this sticker.'
        }
      </span>
    </section>
  `;
}

function renderActionButtons(
  telUrl: string | undefined,
  whatsappUrl: string | undefined,
  reason: string,
  sticker: StickerInfo
): string {
  const s = currentShareSettings(sticker);
  const count = (telUrl ? 1 : 0) + (whatsappUrl ? 1 : 0);
  if (count === 0) return '';

  const waHref = whatsappUrl
    ? appendWhatsappReason(
        whatsappUrl,
        reason,
        s.showPlate !== 'HIDDEN' ? sticker.plateText : undefined
      )
    : '';

  return `
    <div class="direct-grid ${count === 1 ? 'single' : ''}">
      ${
        telUrl
          ? `<a class="btn-call" href="${escapeHtml(telUrl)}">
               ${icons.phoneCallback}
               <span>Normal Call</span>
             </a>`
          : ''
      }
      ${
        whatsappUrl
          ? `<a class="btn-whatsapp" href="${escapeHtml(waHref)}" target="_blank" rel="noopener noreferrer">
               ${icons.whatsapp}
               <span>WhatsApp</span>
             </a>`
          : ''
      }
    </div>
  `;
}

function renderConnectCard(sticker: StickerInfo): string {
  const s = currentShareSettings(sticker);
  const parts: string[] = [];

  const grantOpen =
    state.callRequestState === 'APPROVED' &&
    state.approvedActions &&
    isGrantActive(state.grantExpiresAt);

  // Determine exact effective links for each channel independently
  const telDirect = s.showPhoneCall === 'DIRECT' ? sticker.directActions?.telUrl : undefined;
  const waDirect = s.showWhatsApp === 'DIRECT' ? sticker.directActions?.whatsappUrl : undefined;

  const telApproved =
    s.showPhoneCall === 'ASK_FIRST' && grantOpen ? state.approvedActions?.telUrl : undefined;
  const waApproved =
    s.showWhatsApp === 'ASK_FIRST' && grantOpen ? state.approvedActions?.whatsappUrl : undefined;

  const showTel = telDirect || telApproved;
  const showWa = waDirect || waApproved;

  const needsAskTel = s.showPhoneCall === 'ASK_FIRST' && !telApproved;
  const needsAskWa = s.showWhatsApp === 'ASK_FIRST' && !waApproved;
  const hasAskChannels = needsAskTel || needsAskWa;

  // 1) Render immediately available / approved Call & WhatsApp buttons
  if (showTel || showWa) {
    const isOnlyApproved = !telDirect && !waDirect;
    const countdown = isOnlyApproved ? formatCountdown(state.grantExpiresAt) : null;
    const heading =
      showTel && showWa
        ? isOnlyApproved
          ? 'Call & WhatsApp unlocked'
          : 'Direct Call & WhatsApp'
        : showTel
          ? isOnlyApproved
            ? 'Normal Call unlocked'
            : 'Direct Normal Call'
          : isOnlyApproved
            ? 'WhatsApp unlocked'
            : 'Direct WhatsApp';

    parts.push(`
      <section class="card connect-card" aria-label="Direct contact options">
        <div class="connect-head">
          <h2 class="connect-title">${heading}</h2>
          ${
            countdown
              ? `<span class="expiry-pill">${icons.clock}<span id="grant-countdown">Expires in ${escapeHtml(countdown)}</span></span>`
              : `<span class="expiry-pill">${isOnlyApproved ? 'Approved' : 'Instant'}</span>`
          }
        </div>
        ${renderActionButtons(showTel, showWa, state.sessionReason || state.selectedReason, sticker)}
      </section>
    `);
  }

  // 2) Render Ask-First request card for any remaining ASK_FIRST channel(s)
  if (hasAskChannels) {
    const channelLabel =
      needsAskTel && needsAskWa
        ? 'Call / WhatsApp'
        : needsAskTel
          ? 'Normal Call'
          : 'WhatsApp';

    if (state.callRequestState === 'PENDING') {
      parts.push(`
        <section class="card connect-card" aria-label="Contact request pending">
          <div class="connect-head">
            <h2 class="connect-title">${channelLabel} Access</h2>
          </div>
          <div class="pending-box" role="status" aria-live="polite">
            <span class="spinner dark" aria-hidden="true"></span>
            <span>Waiting for owner to approve… Buttons will unlock automatically here.</span>
          </div>
        </section>
      `);
    } else if (state.callRequestState === 'DENIED') {
      parts.push(`
        <section class="card connect-card" aria-label="Contact request declined">
          <div class="private-box">
            <div class="private-icon">${icons.lock}</div>
            <div>
              <strong>Owner prefers Callback or Chat</strong>
              Direct ${channelLabel} was declined. Please use the enabled option above.
            </div>
          </div>
        </section>
      `);
    } else {
      parts.push(`
        <section class="card connect-card" aria-label="Request ${channelLabel} access">
          <div class="connect-head">
            <h2 class="connect-title">Need ${channelLabel} directly?</h2>
          </div>
          <p style="margin:0;font-size:13px;color:var(--ink-3);">
            To protect privacy, the owner approves ${channelLabel} access with one tap.
          </p>
          <button type="button" class="btn-ask" id="request-call-btn" ${state.requestingCall ? 'disabled' : ''}>
            ${
              state.requestingCall
                ? `<span class="spinner dark" aria-hidden="true"></span><span>Requesting approval…</span>`
                : `${needsAskTel ? icons.phoneCallback : icons.whatsapp}<span>Request ${channelLabel}</span>`
            }
          </button>
        </section>
      `);
    }
  }

  // 3) Both Call & WhatsApp hidden -> show reassuring private mode notice
  if (s.showPhoneCall === 'HIDDEN' && s.showWhatsApp === 'HIDDEN') {
    parts.push(`
      <section class="card connect-card" aria-label="Privacy protection notice">
        <div class="private-box">
          <div class="private-icon">${icons.shield}</div>
          <div>
            <strong>Private contact mode</strong>
            Direct phone and WhatsApp are hidden. ${
              s.allowCallbackRequest || s.allowLiveChat
                ? 'Callback and Live Chat keep both numbers completely private.'
                : 'Contact options are controlled by the vehicle owner.'
            }
          </div>
        </div>
      </section>
    `);
  }

  // 4) Optional Emergency Contact pill (ONLY when backend returns emergencyTelUrl)
  if (s.showEmergencyContact === 'DIRECT' && sticker.emergencyTelUrl) {
    parts.push(`
      <section class="emergency-card" aria-label="Emergency contact">
        <div class="emergency-copy">
          <strong>Emergency contact</strong>
          <span>Towing, accident, or urgent issue</span>
        </div>
        <a class="btn-emergency" href="${escapeHtml(sticker.emergencyTelUrl)}">
          ${icons.phoneCallback}
          <span>Emergency Call</span>
        </a>
      </section>
    `);
  }

  return parts.join('');
}

function renderInactiveCard(sticker: StickerInfo): string {
  const isRevoked = sticker.status === 'REVOKED';
  return `
    <section class="card state-card" role="status">
      <div class="state-icon ${isRevoked ? 'revoked' : 'paused'}">
        ${isRevoked ? icons.ban : icons.pause}
      </div>
      <h2 class="state-title">${isRevoked ? 'This sticker is disabled' : 'Alerts are temporarily paused'}</h2>
      <p class="state-desc">
        ${
          isRevoked
            ? 'The vehicle owner has revoked this QR sticker, so new callback requests and messages are turned off.'
            : 'The owner paused alerts for this vehicle (for example, while parked safely at home). Please check back later.'
        }
      </p>
    </section>
  `;
}

function renderLandingView(): string {
  const demoUrl = new URL(window.location.href);
  demoUrl.search = '?demo=1';
  return `
    <main class="shell">
      ${renderTopBar()}
      <section class="card landing-hero">
        <div class="vehicle-avatar" style="width:62px;height:62px;border-radius:18px;">
          ${vehicleIconSvg('SEDAN')}
        </div>
        <h1 class="landing-title">Reach a car owner in seconds — privately.</h1>
        <p class="landing-sub">
          Scan any ParkPing windshield QR sticker to request a callback or chat anonymously right in your browser. Zero app install.
        </p>
        <a href="${escapeHtml(demoUrl.pathname + demoUrl.search)}" class="btn-primary">
          <span>Try Interactive Demo</span>
          ${icons.arrowRight}
        </a>
        <form id="lookup-form" class="landing-form">
          <label class="sr-only" for="sticker-id-input">Enter sticker ID</label>
          <input
            id="sticker-id-input"
            class="text-input"
            type="text"
            placeholder="Or enter sticker ID…"
            autocomplete="off"
          />
          <button type="submit" class="btn-secondary">Open</button>
        </form>
      </section>
      ${renderFooter()}
    </main>
  `;
}

function renderErrorView(): string {
  const demoUrl = new URL(window.location.href);
  demoUrl.search = '?demo=1';
  const looksLikeDemo = (state.routeStickerId || '').toLowerCase().includes('demo');
  return `
    <main class="shell">
      ${renderTopBar()}
      <section class="card state-card" role="alert">
        <div class="state-icon error">${icons.alert}</div>
        <h1 class="state-title">${looksLikeDemo ? 'This is a Demo QR sticker' : 'Could not load sticker'}</h1>
        <p class="state-desc">${escapeHtml(
          looksLikeDemo
            ? 'This sticker ID is from Demo Mode and is not registered on the live server. Tap below to open it in Interactive Demo Mode, or enter a live sticker ID.'
            : state.error || 'Please check the QR code and try again.'
        )}</p>
        <div style="width:100%;display:grid;gap:8px;margin-top:6px;">
          <a href="${escapeHtml(demoUrl.pathname + demoUrl.search)}" class="${looksLikeDemo ? 'btn-primary' : 'btn-secondary'}">
            ${looksLikeDemo ? 'Open Interactive Demo' : 'Preview Interactive Demo'}
          </a>
          <button type="button" class="${looksLikeDemo ? 'btn-secondary' : 'btn-primary'}" id="retry-load-btn">
            ${icons.refresh}<span>Try Again</span>
          </button>
          <form id="error-lookup-form" class="landing-form" style="margin-top:4px;">
            <label class="sr-only" for="error-sticker-id-input">Enter another sticker ID</label>
            <input
              id="error-sticker-id-input"
              class="text-input"
              type="text"
              placeholder="Enter another sticker ID…"
              value="${escapeHtml(state.routeStickerId || '')}"
              autocomplete="off"
            />
            <button type="submit" class="btn-secondary">Open</button>
          </form>
          <a href="/" class="btn-secondary" style="text-align:center;">
            Back to Home
          </a>
        </div>
      </section>
      ${renderFooter()}
    </main>
  `;
}

function renderLoadingView(): string {
  return `
    <main class="shell">
      ${renderTopBar()}
      <div class="card skeleton-card" aria-busy="true" aria-label="Loading vehicle details">
        <div class="skeleton-row">
          <div class="skeleton-box skeleton-icon"></div>
          <div class="skeleton-col">
            <div class="skeleton-box skeleton-title"></div>
            <div class="skeleton-box skeleton-sub"></div>
          </div>
        </div>
        <div class="skeleton-box skeleton-line"></div>
        <div class="skeleton-box skeleton-btn"></div>
      </div>
      ${renderFooter()}
    </main>
  `;
}

function navigateToSticker(id: string): void {
  const cleanId = id.trim();
  if (!cleanId) return;
  const subPathMatch = window.location.pathname.match(/^(\/[^/]+)\/s\//);
  const prefix = subPathMatch ? subPathMatch[1] : '';
  window.location.href = `${prefix}/s/${encodeURIComponent(cleanId)}`;
}

function render(): void {
  if (!state.routeStickerId) {
    root.innerHTML = renderLandingView();
    bindLandingEvents();
    return;
  }

  if (state.loading) {
    root.innerHTML = renderLoadingView();
    return;
  }

  if (state.error || !state.sticker) {
    root.innerHTML = renderErrorView();
    document.getElementById('retry-load-btn')?.addEventListener('click', () => {
      void loadSticker();
    });
    document.getElementById('error-lookup-form')?.addEventListener('submit', (e) => {
      e.preventDefault();
      const input = document.getElementById('error-sticker-id-input') as HTMLInputElement | null;
      navigateToSticker(input?.value || '');
    });
    return;
  }

  const sticker = state.sticker;
  syncActiveTabToSettings(sticker);

  root.innerHTML = `
    <main class="shell">
      ${renderTopBar()}
      ${renderDemoBar()}
      ${renderVehicleCard(sticker)}
      ${
        sticker.status === 'ACTIVE'
          ? `
            ${renderActionCard(sticker)}
            ${renderConnectCard(sticker)}
          `
          : renderInactiveCard(sticker)
      }
      ${renderFooter()}
    </main>
  `;

  bindAppEvents();
  renderToastOnly();
  ensureCountdown();
}

function scrollChatToBottom(): void {
  const stream = document.getElementById('chat-stream');
  if (stream) {
    stream.scrollTop = stream.scrollHeight;
  }
}

function bindLandingEvents(): void {
  const form = document.getElementById('lookup-form') as HTMLFormElement | null;
  form?.addEventListener('submit', (e) => {
    e.preventDefault();
    const input = document.getElementById('sticker-id-input') as HTMLInputElement | null;
    navigateToSticker(input?.value || '');
  });
}

function bindAppEvents(): void {
  // Demo switcher controls
  document.querySelectorAll<HTMLButtonElement>('[data-demo-mode]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const mode = btn.dataset.demoMode as ContactMode;
      client.setDemoConfig?.({ contactMode: mode });
      if (state.sticker) {
        state.sticker = await client.getSticker(state.sticker.stickerId);
        syncActiveTabToSettings(state.sticker);
      }
      if (mode === 'PRIVATE') {
        state.callRequestState = 'NONE';
        state.approvedActions = null;
      }
      render();
    });
  });

  document.querySelectorAll<HTMLButtonElement>('[data-demo-status]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const status = btn.dataset.demoStatus as StickerStatus;
      client.setDemoConfig?.({ status });
      if (state.sticker) {
        state.sticker = await client.getSticker(state.sticker.stickerId);
      }
      render();
    });
  });

  document.getElementById('demo-share-toggle-btn')?.addEventListener('click', () => {
    state.demoDrawerOpen = !state.demoDrawerOpen;
    render();
  });

  document.querySelectorAll<HTMLButtonElement>('[data-share-toggle]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const key = btn.dataset.shareToggle as keyof ShareSettings;
      if (!state.sticker) return;
      const cur = currentShareSettings(state.sticker);
      client.setDemoConfig?.({ shareSettings: { [key]: !cur[key] } });
      state.sticker = await client.getSticker(state.sticker.stickerId);
      syncActiveTabToSettings(state.sticker);
      render();
    });
  });

  document.querySelectorAll<HTMLButtonElement>('[data-share-key]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const key = btn.dataset.shareKey as keyof ShareSettings;
      const val = btn.dataset.shareVal;
      if (!state.sticker || !val) return;
      client.setDemoConfig?.({ shareSettings: { [key]: val } });
      state.sticker = await client.getSticker(state.sticker.stickerId);
      render();
    });
  });

  document.getElementById('demo-reset-btn')?.addEventListener('click', async () => {
    stopPolling();
    stopCountdown();
    client.resetDemo?.();
    state.sessionId = null;
    state.sessionToken = null;
    state.sessionReason = '';
    state.sessionCallbackPhone = null;
    state.callRequestState = 'NONE';
    state.grantExpiresAt = null;
    state.approvedActions = null;
    state.messages = [];
    state.lastReadMessageCount = 0;
    state.callbackSubmitted = false;
    state.chatDraft = '';
    state.noteText = '';
    state.phoneError = null;
    state.formError = null;
    state.chatError = null;
    if (state.sticker) {
      state.sticker = await client.getSticker(state.sticker.stickerId);
      syncActiveTabToSettings(state.sticker);
    }
    showToast('Demo reset');
    render();
  });

  // Tabs
  document.querySelectorAll<HTMLButtonElement>('[data-tab]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const next = btn.dataset.tab as ActiveTab;
      state.activeTab = next;
      if (next === 'chat') {
        state.lastReadMessageCount = state.messages.length;
      }
      render();
      if (next === 'chat') scrollChatToBottom();
    });
  });

  // Reason chips
  document.querySelectorAll<HTMLButtonElement>('[data-reason]').forEach((btn) => {
    btn.addEventListener('click', () => {
      state.selectedReason = btn.dataset.reason || 'Blocking exit';
      render();
    });
  });

  // Callback form fields
  const phoneInput = document.getElementById('callback-phone') as HTMLInputElement | null;
  phoneInput?.addEventListener('input', () => {
    state.callbackPhoneRaw = phoneInput.value;
    if (state.phoneError) {
      const check = normalizeIndianPhone(state.callbackPhoneRaw);
      if (check.valid) {
        state.phoneError = null;
        phoneInput.closest('.phone-wrap')?.classList.remove('invalid');
        const errEl = phoneInput.closest('.field-group')?.querySelector('.field-error');
        if (errEl) errEl.remove();
      }
    }
  });

  const nameInput = document.getElementById('scanner-name') as HTMLInputElement | null;
  nameInput?.addEventListener('input', () => {
    state.scannerName = nameInput.value;
  });

  const noteInput = document.getElementById('callback-note') as HTMLTextAreaElement | null;
  noteInput?.addEventListener('input', () => {
    state.noteText = noteInput.value;
  });

  const hpInput = document.getElementById('website-hp') as HTMLInputElement | null;
  hpInput?.addEventListener('input', () => {
    state.honeypot = hpInput.value;
  });

  const hpChatInput = document.getElementById('website-hp-chat') as HTMLInputElement | null;
  hpChatInput?.addEventListener('input', () => {
    state.honeypot = hpChatInput.value;
  });

  // Callback submit
  const callbackForm = document.getElementById('callback-form') as HTMLFormElement | null;
  callbackForm?.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (!state.sticker || state.submitting) return;

    const normalized = normalizeIndianPhone(state.callbackPhoneRaw);
    if (!normalized.valid) {
      state.phoneError = normalized.error || 'Enter a valid 10-digit mobile number.';
      render();
      document.getElementById('callback-phone')?.focus();
      return;
    }

    state.phoneError = null;
    state.formError = null;
    state.submitting = true;
    render();

    try {
      const res = await client.createAlert(state.sticker.stickerId, {
        alertType: 'CALLBACK_REQUEST',
        reason: state.selectedReason,
        message: state.noteText.trim() || `Please call me back regarding: ${state.selectedReason}.`,
        scannerName: state.scannerName.trim() || undefined,
        callbackPhone: normalized.e164,
        website: state.honeypot || undefined,
      });

      state.sessionId = res.sessionId;
      state.sessionToken = res.sessionToken;
      state.sessionReason = state.selectedReason;
      state.sessionCallbackPhone = normalized.display;
      state.sessionStatus = res.status;
      state.callRequestState = res.callRequestState;
      state.messages = res.messages;
      state.callbackSubmitted = true;

      if (!state.isDemo) {
        saveSession(state.sticker.stickerId, {
          sessionId: res.sessionId,
          sessionToken: res.sessionToken,
          reason: state.selectedReason,
          alertType: 'CALLBACK_REQUEST',
          callbackPhone: normalized.display,
          scannerName: state.scannerName.trim() || undefined,
          createdAt: Date.now(),
        });
      }

      scheduleNextPoll(false);
    } catch (err) {
      state.formError = err instanceof Error ? err.message : 'Could not send callback request.';
    } finally {
      state.submitting = false;
      render();
    }
  });

  // Ring confirmation actions
  document.getElementById('goto-chat-btn')?.addEventListener('click', () => {
    state.activeTab = 'chat';
    state.lastReadMessageCount = state.messages.length;
    render();
    scrollChatToBottom();
  });

  document.getElementById('new-callback-btn')?.addEventListener('click', () => {
    state.callbackSubmitted = false;
    state.noteText = '';
    state.formError = null;
    render();
  });

  // Chat starter form
  const chatStartInput = document.getElementById('chat-start-input') as HTMLTextAreaElement | null;
  chatStartInput?.addEventListener('input', () => {
    state.chatDraft = chatStartInput.value;
  });

  const chatStartForm = document.getElementById('chat-start-form') as HTMLFormElement | null;
  chatStartForm?.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (!state.sticker || state.chatSending) return;
    const text = state.chatDraft.trim() || `Hi, ${state.selectedReason.toLowerCase()} — please check your car.`;
    state.chatError = null;
    state.chatSending = true;
    render();

    try {
      const res = await client.createAlert(state.sticker.stickerId, {
        alertType: 'MESSAGE',
        reason: state.selectedReason,
        message: text,
        scannerName: state.scannerName.trim() || undefined,
        website: state.honeypot || undefined,
      });

      state.sessionId = res.sessionId;
      state.sessionToken = res.sessionToken;
      state.sessionReason = state.selectedReason;
      state.sessionStatus = res.status;
      state.callRequestState = res.callRequestState;
      state.messages = res.messages;
      state.lastReadMessageCount = res.messages.length;
      state.chatDraft = '';

      if (!state.isDemo) {
        saveSession(state.sticker.stickerId, {
          sessionId: res.sessionId,
          sessionToken: res.sessionToken,
          reason: state.selectedReason,
          alertType: 'MESSAGE',
          createdAt: Date.now(),
        });
      }

      scheduleNextPoll(false);
    } catch (err) {
      state.chatError = err instanceof Error ? err.message : 'Unable to start chat.';
    } finally {
      state.chatSending = false;
      render();
      scrollChatToBottom();
    }
  });

  // Chat reply form
  const chatInput = document.getElementById('chat-input') as HTMLTextAreaElement | null;
  chatInput?.addEventListener('input', () => {
    state.chatDraft = chatInput.value;
  });
  chatInput?.addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      (document.getElementById('chat-reply-form') as HTMLFormElement | null)?.requestSubmit();
    }
  });

  const sendChatMessage = async (text: string) => {
    if (!state.sessionId || !state.sessionToken || state.chatSending) return;
    const trimmed = text.trim();
    if (!trimmed) return;

    state.chatError = null;
    state.chatSending = true;
    state.chatDraft = '';
    render();

    try {
      const res = await client.sendMessage(state.sessionId, state.sessionToken, trimmed);
      state.messages = [...state.messages, res.message];
      state.lastReadMessageCount = state.messages.length;
      scheduleNextPoll(false);
    } catch (err) {
      state.chatDraft = trimmed;
      state.chatError = err instanceof Error ? err.message : 'Failed to send message.';
    } finally {
      state.chatSending = false;
      render();
      scrollChatToBottom();
      document.getElementById('chat-input')?.focus();
    }
  };

  document.getElementById('chat-reply-form')?.addEventListener('submit', (e) => {
    e.preventDefault();
    void sendChatMessage(state.chatDraft);
  });

  document.querySelectorAll<HTMLButtonElement>('[data-followup]').forEach((btn) => {
    btn.addEventListener('click', () => {
      void sendChatMessage(btn.dataset.followup || '');
    });
  });

  // Ask-First Call / WhatsApp request
  document.getElementById('request-call-btn')?.addEventListener('click', async () => {
    if (!state.sticker || state.requestingCall) return;
    state.requestingCall = true;
    render();

    try {
      if (state.sessionId && state.sessionToken) {
        const res = await client.requestCall(
          state.sessionId,
          state.sessionToken,
          state.selectedReason
        );
        state.callRequestState = res.callRequestState;
      } else {
        const res = await client.createAlert(state.sticker.stickerId, {
          alertType: 'CALL_ACCESS_REQUEST',
          reason: state.selectedReason,
          message: `Requesting Call / WhatsApp access (${state.selectedReason}).`,
          scannerName: state.scannerName.trim() || undefined,
          website: state.honeypot || undefined,
        });
        state.sessionId = res.sessionId;
        state.sessionToken = res.sessionToken;
        state.sessionReason = state.selectedReason;
        state.sessionStatus = res.status;
        state.callRequestState = res.callRequestState === 'NONE' ? 'PENDING' : res.callRequestState;
        state.messages = res.messages;

        if (!state.isDemo) {
          saveSession(state.sticker.stickerId, {
            sessionId: res.sessionId,
            sessionToken: res.sessionToken,
            reason: state.selectedReason,
            alertType: 'CALL_ACCESS_REQUEST',
            createdAt: Date.now(),
          });
        }
      }

      showToast('Contact request sent to the owner');
      scheduleNextPoll(false);
    } catch (err) {
      showToast(err instanceof Error ? err.message : 'Unable to send request right now.');
    } finally {
      state.requestingCall = false;
      render();
    }
  });
}

void loadSticker();
