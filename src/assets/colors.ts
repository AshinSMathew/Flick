// ── Color Palette ─────────────────────────────────────────────────────────────
export const Colors = {
  // Backgrounds
  bg: '#09090F',
  bgCard: '#12121E',
  bgCardHover: '#1A1A2E',
  bgOverlay: 'rgba(9, 9, 15, 0.85)',

  // Primary accent — deep violet
  primary: '#6366F1',
  primaryLight: '#818CF8',
  primaryDark: '#4F46E5',
  primaryGlow: 'rgba(99, 102, 241, 0.25)',

  // Secondary accent — electric cyan
  cyan: '#22D3EE',
  cyanLight: '#67E8F9',
  cyanDark: '#0891B2',
  cyanGlow: 'rgba(34, 211, 238, 0.2)',

  // Success — emerald
  emerald: '#10B981',
  emeraldLight: '#34D399',
  emeraldGlow: 'rgba(16, 185, 129, 0.2)',

  // Warning — amber
  amber: '#F59E0B',
  amberLight: '#FCD34D',
  amberGlow: 'rgba(245, 158, 11, 0.2)',

  // Danger — rose
  rose: '#F43F5E',
  roseGlow: 'rgba(244, 63, 94, 0.2)',

  // App brand colors
  instagram: '#E1306C',
  youtube: '#FF0000',
  tiktok: '#69C9D0',

  // Text
  textPrimary: '#F1F5F9',
  textSecondary: '#94A3B8',
  textMuted: '#475569',
  textDisabled: '#334155',

  // Borders
  border: 'rgba(148, 163, 184, 0.1)',
  borderActive: 'rgba(99, 102, 241, 0.4)',

  // Gradients (used as arrays for LinearGradient)
  gradientPrimary: ['#6366F1', '#22D3EE'] as [string, string],
  gradientCard: ['rgba(18, 18, 30, 0.95)', 'rgba(26, 26, 46, 0.9)'] as [string, string],
  gradientHome: ['#09090F', '#0F0F1E', '#12121E'] as [string, string, string],
  gradientAchievement: ['#F59E0B', '#EF4444'] as [string, string],
  gradientEmerald: ['#10B981', '#22D3EE'] as [string, string],
};

export type ColorKey = keyof typeof Colors;
