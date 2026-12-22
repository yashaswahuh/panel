export const PANEL_COLORS = Object.freeze({
  dark: Object.freeze({
    background: '#0E0E11',
    surface: '#17171C',
    surfaceRaised: '#222229',
    textPrimary: '#F3F2F5',
    textSecondary: '#B4B0BE',
    textMuted: '#8C8896',
    outline: 'rgba(255, 255, 255, 0.141)',
    outlineSubtle: 'rgba(255, 255, 255, 0.078)',
    accent: '#E53935',
    accentOn: '#FFFFFF',
    accentSoft: '#3A1617',
    accentOnSoft: '#FFD8D6',
    success: '#34C77B',
    successOn: '#042413',
    successSoft: '#123222',
    successOnSoft: '#C5F4DA',
    warning: '#E5A93B',
    warningOn: '#1F1300',
    warningSoft: '#362810',
    warningOnSoft: '#FFE6B8',
    accents: Object.freeze({
      crimson: { accent: '#E53935', on: '#FFFFFF', soft: '#3A1617', onSoft: '#FFD8D6' },
      gold: { accent: '#E5A93B', on: '#1F1300', soft: '#362810', onSoft: '#FFE6B8' },
      cosmic: { accent: '#4C9BFF', on: '#FFFFFF', soft: '#122842', onSoft: '#D0E5FF' },
      emerald: { accent: '#34C77B', on: '#042413', soft: '#123222', onSoft: '#C5F4DA' },
      violet: { accent: '#9F77F5', on: '#FFFFFF', soft: '#251A42', onSoft: '#E7DCFF' },
    }),
  }),
  amoled: Object.freeze({
    background: '#000000',
    surfaceLowest: '#000000',
    surfaceLow: '#0E0E11',
    surface: '#0E0E11',
    surfaceRaised: '#1A1A20',
  }),
  light: Object.freeze({
    background: '#F6F6F8',
    surface: '#FFFFFF',
    surfaceRaised: '#ECEBEF',
    textPrimary: '#161519',
    textSecondary: '#4A4752',
    textMuted: '#6B6774',
    outline: 'rgba(22, 21, 25, 0.141)',
    outlineSubtle: 'rgba(22, 21, 25, 0.071)',
    accent: '#C62828',
    accentOn: '#FFFFFF',
    accentSoft: '#FCE4E4',
    accentOnSoft: '#4A0A0A',
    success: '#16794B',
    successOn: '#FFFFFF',
    successSoft: '#D5F2E2',
    successOnSoft: '#00290E',
    warning: '#9E6A0A',
    warningOn: '#FFFFFF',
    warningSoft: '#FCEFD2',
    warningOnSoft: '#331C00',
    accents: Object.freeze({
      crimson: { accent: '#C62828', on: '#FFFFFF', soft: '#FCE4E4', onSoft: '#4A0A0A' },
      gold: { accent: '#9E6A0A', on: '#FFFFFF', soft: '#FCEFD2', onSoft: '#331C00' },
      cosmic: { accent: '#1D62C9', on: '#FFFFFF', soft: '#DCEBFF', onSoft: '#00204A' },
      emerald: { accent: '#137E49', on: '#FFFFFF', soft: '#D3F2E2', onSoft: '#002B13' },
      violet: { accent: '#6B32C9', on: '#FFFFFF', soft: '#ECE3FF', onSoft: '#23005C' },
    }),
  }),
});

export const PUBLISHER_BADGES = Object.freeze({
  marvel: Object.freeze({ id: 'marvel', label: 'Marvel', color: '#E53935' }),
  dc: Object.freeze({ id: 'dc', label: 'DC', color: '#2B7CE9' }),
  dark_horse: Object.freeze({ id: 'dark_horse', label: 'Dark Horse', color: '#E09A2B' }),
  image: Object.freeze({ id: 'image', label: 'Image', color: '#65B36E' }),
  idw: Object.freeze({ id: 'idw', label: 'IDW', color: '#8B6FD9' }),
  boom: Object.freeze({ id: 'boom', label: 'BOOM!', color: '#DE6B8A' }),
  indie: Object.freeze({ id: 'indie', label: 'Indie', color: '#8C8896' }),
});

export const PANEL_TYPOGRAPHY = Object.freeze({
  sansFamily: 'Plus Jakarta Sans',
  monoFamily: 'JetBrains Mono',
  weights: Object.freeze({
    normal: 400,
    semibold: 600,
  }),
  scale: Object.freeze({
    title: Object.freeze({ fontSize: 22, lineHeight: 28, letterSpacing: -0.2, weight: 600 }),
    section: Object.freeze({ fontSize: 16, lineHeight: 22, letterSpacing: 0, weight: 600 }),
    body: Object.freeze({ fontSize: 14, lineHeight: 20, letterSpacing: 0.1, weight: 400 }),
    bodyStrong: Object.freeze({ fontSize: 14, lineHeight: 20, letterSpacing: 0.1, weight: 600 }),
    caption: Object.freeze({ fontSize: 12, lineHeight: 16, letterSpacing: 0.2, weight: 400 }),
    captionStrong: Object.freeze({ fontSize: 12, lineHeight: 16, letterSpacing: 0.2, weight: 600 }),
    mono: Object.freeze({ fontSize: 11, lineHeight: 14, letterSpacing: 0, weight: 400 }),
  }),
});

export const PANEL_SPACING = Object.freeze({
  xs: 4,
  sm: 8,
  md: 12,
  lg: 16,
  xl: 24,
  xxl: 32,
  screenPadding: 16,
  sectionGap: 24,
  touchTarget: 48,
});

export const PANEL_RADII = Object.freeze({
  thumb: 8,
  card: 12,
  sheet: 20,
  chip: 9999,
});

export const PANEL_MOTION = Object.freeze({
  fastMs: 160,
  defaultMs: 220,
  easing: 'cubic-bezier(0.4, 0, 0.2, 1)',
});

export const PANEL_TOKENS = Object.freeze({
  colors: PANEL_COLORS,
  publishers: PUBLISHER_BADGES,
  typography: PANEL_TYPOGRAPHY,
  spacing: PANEL_SPACING,
  radii: PANEL_RADII,
  motion: PANEL_MOTION,
});

export function getPublisherBadge(publisherId) {
  const key = String(publisherId || '').trim().toLowerCase();
  return PUBLISHER_BADGES[key] || PUBLISHER_BADGES.indie;
}

export function getThemePalette(mode = 'dark', { amoled = false, accent = 'crimson' } = {}) {
  const isLight = mode === 'light';
  const base = isLight ? PANEL_COLORS.light : PANEL_COLORS.dark;
  const accentSet = base.accents[accent] || base.accents.crimson;
  const surfaceOverrides = !isLight && amoled
    ? {
        background: PANEL_COLORS.amoled.background,
        surface: PANEL_COLORS.amoled.surface,
        surfaceRaised: PANEL_COLORS.amoled.surfaceRaised,
      }
    : {};
  return {
    ...base,
    ...surfaceOverrides,
    accent: accentSet.accent,
    accentOn: accentSet.on,
    accentSoft: accentSet.soft,
    accentOnSoft: accentSet.onSoft,
  };
}

const api = {
  PANEL_COLORS,
  PUBLISHER_BADGES,
  PANEL_TYPOGRAPHY,
  PANEL_SPACING,
  PANEL_RADII,
  PANEL_MOTION,
  PANEL_TOKENS,
  getPublisherBadge,
  getThemePalette,
};

if (typeof globalThis !== 'undefined') {
  globalThis.PanelCore = Object.assign(globalThis.PanelCore || {}, api, { tokens: api });
}
