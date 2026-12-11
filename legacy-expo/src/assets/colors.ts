// ── Sophisticated Playful Design System Color Palette ────────────────────────
export const Colors = {
  // Primary Palette
  bg: '#eeebe3',           // Off-White background
  charcoal: '#171e19',     // Charcoal primary text & dark containers
  grayGreen: '#b7c6c2',    // Gray-Green borders, secondary text, muted elements
  vibrantRed: '#ca0013',   // Vibrant Red primary action CTAs & FAB
  white: '#ffffff',        // Card background

  // Legacy & Compatibility Aliases
  primary: '#ca0013',
  primaryLight: '#e5383b',
  primaryDark: '#900c19',
  primaryGlow: 'rgba(202, 0, 19, 0.2)',
  cyan: '#b7c6c2',
  cyanLight: '#d1deda',
  cyanDark: '#8a9a95',
  cyanGlow: 'rgba(183, 198, 194, 0.2)',
  emerald: '#10B981',
  amber: '#F59E0B',
  rose: '#ca0013',
  bgCard: '#ffffff',
  bgCardHover: '#f7f5f0',
  bgOverlay: 'rgba(23, 30, 25, 0.85)',
  border: 'rgba(183, 198, 194, 0.3)',
  borderActive: '#ca0013',

  // Functional & Derived Tokens
  cardBg: '#ffffff',
  cardBorder: 'rgba(183, 198, 194, 0.3)',
  cardBorderSubtle: 'rgba(183, 198, 194, 0.2)',
  bentoBg: 'rgba(255, 255, 255, 0.8)',
  textPrimary: '#171e19',
  textSecondary: '#5a6864',
  textMuted: '#b7c6c2',
  textDisabled: '#94a3b8',
  textOnDark: '#ffffff',

  // App Brands
  instagram: '#E1306C',
  youtube: '#FF0000',
  tiktok: '#00F2FE',

  // Status & Accents
  success: '#10B981',
  warning: '#F59E0B',
  danger: '#ca0013',
  info: '#3B82F6',

  // Gradients
  gradientPrimary: ['#ca0013', '#171e19'] as const,
  gradientCard: ['#ffffff', '#f7f5f0'] as const,
  gradientHome: ['#eeebe3', '#eeebe3', '#eeebe3'] as const,
  gradientAchievement: ['#ca0013', '#171e19'] as const,
  gradientEmerald: ['#10B981', '#b7c6c2'] as const,

  // Shadow
  shadowSoft: {
    shadowColor: '#000000',
    shadowOffset: { width: 0, height: 10 },
    shadowOpacity: 0.08,
    shadowRadius: 20,
    elevation: 4,
  },
  shadowRed: {
    shadowColor: '#ca0013',
    shadowOffset: { width: 0, height: 6 },
    shadowOpacity: 0.3,
    shadowRadius: 12,
    elevation: 6,
  },
};

export type ColorKey = keyof typeof Colors;
