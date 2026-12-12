import type { TextStyle } from 'react-native';

export const colors = {
  // Viewfinder & dark surfaces
  void: '#000000',
  canvas: '#050608',
  surface: '#11141A',
  surfaceElevated: '#1A1F29',
  surfaceMuted: '#0B0E14',
  scrim: 'rgba(5, 6, 8, 0.56)',
  scrimStrong: 'rgba(5, 6, 8, 0.84)',
  glass: 'rgba(17, 20, 26, 0.72)',
  glassActive: 'rgba(245, 158, 11, 0.20)',
  glassBorder: 'rgba(255, 255, 255, 0.16)',
  borderSubtle: '#1F2937',

  // Typography
  textPrimary: '#F9FAFB',
  textSecondary: '#9CA3AF',
  textMuted: '#6B7280',
  textOnAccent: '#050608',

  // Semantic & camera HUD accents
  accent: '#F59E0B',
  accentBright: '#FBBF24',
  primaryAction: '#2563EB',
  recordRed: '#EF4444',
  recordRedActive: '#DC2626',
  recordScrim: 'rgba(220, 38, 38, 0.22)',
  success: '#10B981',
  successScrim: 'rgba(16, 185, 129, 0.20)',
  warning: '#FBBF24',
  warningScrim: 'rgba(251, 191, 36, 0.18)',
  danger: '#F87171',
  dangerScrim: 'rgba(248, 113, 113, 0.18)',

  // Overlays
  gridLine: 'rgba(255, 255, 255, 0.28)',
  horizonLine: 'rgba(255, 255, 255, 0.65)',
  horizonReference: 'rgba(255, 255, 255, 0.35)',
  shutterWhite: '#FFFFFF',
  shutterRing: 'rgba(255, 255, 255, 0.90)',
} as const;

export const spacing = {
  xxs: 2,
  xs: 4,
  sm: 8,
  md: 12,
  lg: 16,
  xl: 24,
  xxl: 32,
} as const;

export const radii = {
  xs: 6,
  sm: 8,
  md: 12,
  lg: 16,
  pill: 999,
} as const;

export const zIndex = {
  preview: 0,
  overlay: 10,
  reticle: 20,
  hud: 30,
  modal: 50,
} as const;

export const hitSlop = {
  top: 8,
  bottom: 8,
  left: 8,
  right: 8,
} as const;

export const typography = {
  display: {
    fontSize: 48,
    lineHeight: 54,
    fontWeight: '700',
    letterSpacing: -1,
  } satisfies TextStyle,
  title: {
    fontSize: 20,
    lineHeight: 26,
    fontWeight: '700',
    letterSpacing: -0.2,
  } satisfies TextStyle,
  subtitle: {
    fontSize: 15,
    lineHeight: 20,
    fontWeight: '600',
  } satisfies TextStyle,
  body: {
    fontSize: 14,
    lineHeight: 20,
    fontWeight: '400',
  } satisfies TextStyle,
  label: {
    fontSize: 12,
    lineHeight: 16,
    fontWeight: '600',
    letterSpacing: 0.3,
  } satisfies TextStyle,
  caption: {
    fontSize: 11,
    lineHeight: 14,
    fontWeight: '500',
    letterSpacing: 0.2,
  } satisfies TextStyle,
  monoChip: {
    fontSize: 12,
    lineHeight: 16,
    fontWeight: '700',
    fontVariant: ['tabular-nums'],
    letterSpacing: 0.3,
  } satisfies TextStyle,
} as const;
