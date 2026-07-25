import { StyleSheet, TextStyle } from 'react-native';

export const FontFamily = {
  thin: 'System',
  light: 'System',
  regular: 'System',
  medium: 'System',
  semiBold: 'System',
  bold: 'System',
  extraBold: 'System',
};

export const FontSize = {
  xs: 11,
  sm: 13,
  base: 15,
  md: 17,
  lg: 19,
  xl: 22,
  '2xl': 26,
  '3xl': 32,
  '4xl': 40,
  '5xl': 52,
  hero: 68,
};

export const LineHeight = {
  tight: 1.2,
  normal: 1.5,
  relaxed: 1.75,
};

export const Typography = StyleSheet.create({
  heroNumber: {
    fontSize: FontSize.hero,
    fontWeight: '800',
    letterSpacing: -2,
  } as TextStyle,
  display: {
    fontSize: FontSize['4xl'],
    fontWeight: '700',
    letterSpacing: -1,
  } as TextStyle,
  h1: {
    fontSize: FontSize['3xl'],
    fontWeight: '700',
    letterSpacing: -0.5,
  } as TextStyle,
  h2: {
    fontSize: FontSize['2xl'],
    fontWeight: '600',
  } as TextStyle,
  h3: {
    fontSize: FontSize.xl,
    fontWeight: '600',
  } as TextStyle,
  h4: {
    fontSize: FontSize.lg,
    fontWeight: '600',
  } as TextStyle,
  bodyLarge: {
    fontSize: FontSize.md,
    fontWeight: '400',
    lineHeight: FontSize.md * 1.5,
  } as TextStyle,
  body: {
    fontSize: FontSize.base,
    fontWeight: '400',
    lineHeight: FontSize.base * 1.5,
  } as TextStyle,
  bodySmall: {
    fontSize: FontSize.sm,
    fontWeight: '400',
    lineHeight: FontSize.sm * 1.5,
  } as TextStyle,
  label: {
    fontSize: FontSize.xs,
    fontWeight: '600',
    letterSpacing: 1.2,
    textTransform: 'uppercase',
  } as TextStyle,
  caption: {
    fontSize: FontSize.xs,
    fontWeight: '400',
  } as TextStyle,
  mono: {
    fontSize: FontSize.base,
    fontFamily: 'monospace',
  } as TextStyle,
});
