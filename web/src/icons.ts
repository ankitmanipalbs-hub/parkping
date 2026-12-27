const S = 'viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.85" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"';

export function brandLogoSvg(): string {
  return `<svg width="26" height="26" viewBox="0 0 32 32" fill="none" aria-hidden="true">
    <rect width="32" height="32" rx="10" fill="#2563EB"/>
    <path d="M8.5 19.2l1.8-5.3A2.2 2.2 0 0112.4 12.3h7.2a2.2 2.2 0 012.1 1.6l1.8 5.3M8.5 19.2v2.9a1.1 1.1 0 001.1 1.1h1.5a1.1 1.1 0 001.1-1.1v-1h7.6v1a1.1 1.1 0 001.1 1.1h1.5a1.1 1.1 0 001.1-1.1v-2.9M8.5 19.2h15" stroke="#fff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
    <circle cx="12.2" cy="17" r="1" fill="#fff"/>
    <circle cx="19.8" cy="17" r="1" fill="#fff"/>
    <circle cx="24" cy="8.5" r="3.2" fill="#10B981" stroke="#fff" stroke-width="1.5"/>
  </svg>`;
}

export function vehicleIconSvg(type?: string): string {
  const key = (type || 'SEDAN').toUpperCase();
  switch (key) {
    case 'SUV':
      return `<svg ${S} width="28" height="28"><path d="M3 15.5l1.6-5.2A2 2 0 016.5 9h9.8a2 2 0 011.6.8L20.5 13l1.1.4a1.5 1.5 0 01.9 1.4V17a1 1 0 01-1 1H20"/><path d="M3 15.5V17a1 1 0 001 1h1.2M9.2 18h6.6M5.5 13h14"/><circle cx="7.2" cy="18" r="2"/><circle cx="17.8" cy="18" r="2"/></svg>`;
    case 'HATCHBACK':
      return `<svg ${S} width="28" height="28"><path d="M3.5 15.5L5.2 11a2 2 0 011.9-1.3h6.4a2 2 0 011.5.7l3 3.4 1.6.6a1.4 1.4 0 01.9 1.3V17a1 1 0 01-1 1h-1"/><path d="M3.5 15.5V17a1 1 0 001 1h.8M9.3 18h5.7M5.2 13.8h12.2"/><circle cx="7.3" cy="18" r="2"/><circle cx="17" cy="18" r="2"/></svg>`;
    case 'BIKE':
      return `<svg ${S} width="28" height="28"><circle cx="6.2" cy="16.8" r="3.2"/><circle cx="17.8" cy="16.8" r="3.2"/><path d="M6.2 16.8l4.1-6.5h4.2l3.3 6.5M10.3 10.3l2.2 6.5H17M13.5 7.5h3l1.2 2.8M7.8 9.8h3.3"/></svg>`;
    case 'EV':
      return `<svg ${S} width="28" height="28"><path d="M3.5 15.2l1.8-4.5A2 2 0 017.2 9.4h7.1a2 2 0 011.7.9l2.1 3 1.5.5a1.4 1.4 0 01.9 1.3v1.6a1 1 0 01-1 1h-.8"/><path d="M3.5 15.2v1.5a1 1 0 001 1h.8M9.3 17.7h5.4"/><circle cx="7.3" cy="17.7" r="2"/><circle cx="16.8" cy="17.7" r="2"/><path d="M12.2 5l-1.5 2.6h2.2l-1.3 2.4"/></svg>`;
    case 'VAN':
      return `<svg ${S} width="28" height="28"><path d="M3 16.5V9.5A1.5 1.5 0 014.5 8h10.2a1.5 1.5 0 011.2.6l2.9 3.7 1.7.7a1.4 1.4 0 01.8 1.3v2.2a1 1 0 01-1 1H20"/><path d="M3 16.5a1 1 0 001 1h1.2M9.2 17.5h6.8M3 12.8h15.8M11 8v4.8"/><circle cx="7.2" cy="17.5" r="2"/><circle cx="18" cy="17.5" r="2"/></svg>`;
    case 'SEDAN':
    default:
      return `<svg ${S} width="28" height="28"><path d="M3 15.5l1.2-2.2 2.1-3.8A2 2 0 018 8.5h6.8a2 2 0 011.7 1l2 3.3 1.6.7a1.5 1.5 0 01.9 1.4V17a1 1 0 01-1 1h-.8"/><path d="M3 15.5V17a1 1 0 001 1h1.2M9.2 18h6.2M4.8 13.2h14.2"/><circle cx="7.2" cy="18" r="2"/><circle cx="17.3" cy="18" r="2"/></svg>`;
  }
}

export const icons = {
  phoneCallback: `<svg ${S} width="18" height="18"><path d="M22 16.92v3a2 2 0 01-2.18 2 19.79 19.79 0 01-8.63-3.07 19.5 19.5 0 01-6-6 19.79 19.79 0 01-3.07-8.67A2 2 0 014.11 2h3a2 2 0 012 1.72c.13.96.36 1.9.7 2.81a2 2 0 01-.45 2.11L8.09 9.91a16 16 0 006 6l1.27-1.27a2 2 0 012.11-.45c.91.34 1.85.57 2.81.7A2 2 0 0122 16.92z"/></svg>`,
  phoneRing: `<svg ${S} width="26" height="26"><path d="M15.05 5A5 5 0 0119 8.95M15.05 1A9 9 0 0123 8.94m-1 7.98v3a2 2 0 01-2.18 2 19.79 19.79 0 01-8.63-3.07 19.5 19.5 0 01-6-6 19.79 19.79 0 01-3.07-8.67A2 2 0 014.11 2h3a2 2 0 012 1.72c.13.96.36 1.9.7 2.81a2 2 0 01-.45 2.11L8.09 9.91a16 16 0 006 6l1.27-1.27a2 2 0 012.11-.45c.91.34 1.85.57 2.81.7A2 2 0 0122 16.92z"/></svg>`,
  chat: `<svg ${S} width="18" height="18"><path d="M21 15a2 2 0 01-2 2H7l-4 4V5a2 2 0 012-2h14a2 2 0 012 2z"/></svg>`,
  whatsapp: `<svg width="19" height="19" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M12.04 2C6.58 2 2.13 6.45 2.13 11.91c0 1.75.46 3.45 1.32 4.95L2.05 22l5.25-1.38c1.45.79 3.08 1.21 4.74 1.21 5.46 0 9.91-4.45 9.91-9.91C21.95 6.45 17.5 2 12.04 2zm5.78 13.96c-.24.68-1.41 1.31-1.96 1.39-.5.07-1.13.1-1.83-.12-.42-.13-.96-.31-1.65-.61-2.9-1.25-4.79-4.18-4.94-4.38-.14-.19-1.18-1.57-1.18-3 0-1.43.75-2.13 1.02-2.42.26-.29.58-.36.77-.36h.55c.18 0 .42-.07.65.5.24.58.82 2 .89 2.14.07.15.12.32.02.51-.1.19-.14.31-.29.48-.14.17-.3.38-.43.51-.14.14-.29.3-.13.59.17.29.75 1.23 1.61 1.99 1.11.99 2.04 1.29 2.33 1.44.29.14.46.12.63-.07.17-.19.72-.84.91-1.13.19-.29.38-.24.65-.14.26.1 1.68.79 1.97.94.29.14.48.22.55.34.07.12.07.7-.17 1.37z"/></svg>`,
  shield: `<svg ${S} width="18" height="18"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/><path d="M9 12l2 2 4-4"/></svg>`,
  lock: `<svg ${S} width="16" height="16"><rect x="3" y="11" width="18" height="11" rx="2" ry="2"/><path d="M7 11V7a5 5 0 0110 0v4"/></svg>`,
  arrowRight: `<svg ${S} width="18" height="18"><path d="M5 12h14M13 6l6 6-6 6"/></svg>`,
  send: `<svg ${S} width="18" height="18"><path d="M22 2L11 13M22 2l-7 20-4-9-9-4 20-7z"/></svg>`,
  check: `<svg ${S} width="18" height="18"><path d="M20 6L9 17l-5-5"/></svg>`,
  clock: `<svg ${S} width="15" height="15"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/></svg>`,
  alert: `<svg ${S} width="18" height="18"><path d="M10.29 3.86L1.82 18a2 2 0 001.71 3h16.94a2 2 0 001.71-3L13.71 3.86a2 2 0 00-3.42 0z"/><path d="M12 9v4M12 17h.01"/></svg>`,
  pause: `<svg ${S} width="20" height="20"><circle cx="12" cy="12" r="9"/><path d="M10 9v6M14 9v6"/></svg>`,
  ban: `<svg ${S} width="20" height="20"><circle cx="12" cy="12" r="9"/><path d="M5.6 5.6l12.8 12.8"/></svg>`,
  pin: `<svg ${S} width="14" height="14"><path d="M21 10c0 7-9 13-9 13s-9-6-9-13a9 9 0 0118 0z"/><circle cx="12" cy="10" r="3"/></svg>`,
  user: `<svg ${S} width="14" height="14"><path d="M20 21v-2a4 4 0 00-4-4H8a4 4 0 00-4 4v2"/><circle cx="12" cy="7" r="4"/></svg>`,
  sliders: `<svg ${S} width="14" height="14"><line x1="4" y1="21" x2="4" y2="14"/><line x1="4" y1="10" x2="4" y2="3"/><line x1="12" y1="21" x2="12" y2="12"/><line x1="12" y1="8" x2="12" y2="3"/><line x1="20" y1="21" x2="20" y2="16"/><line x1="20" y1="12" x2="20" y2="3"/><line x1="1" y1="14" x2="7" y2="14"/><line x1="9" y1="8" x2="15" y2="8"/><line x1="17" y1="16" x2="23" y2="16"/></svg>`,
  chevronDown: `<svg ${S} width="15" height="15"><path d="M6 9l6 6 6-6"/></svg>`,
  refresh: `<svg ${S} width="16" height="16"><path d="M23 4v6h-6M1 20v-6h6"/><path d="M3.51 9a9 9 0 0114.85-3.36L23 10M1 14l4.64 4.36A9 9 0 0020.49 15"/></svg>`,
  spark: `<svg ${S} width="14" height="14"><path d="M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9L12 3z"/></svg>`,
};
