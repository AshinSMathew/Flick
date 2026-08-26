/**
 * ScreenSizeCalculator.ts
 * Computes physical screen height, width, and physical scroll distance (in meters)
 * based on the mobile device's diagonal screen size (in inches).
 */

import { Dimensions } from 'react-native';

export interface PhonePreset {
  id: string;
  name: string;
  diagonalInches: number;
}

export const PHONE_PRESETS: PhonePreset[] = [
  { id: 'standard_6_1', name: '6.1" (iPhone 15 / Standard)', diagonalInches: 6.1 },
  { id: 'large_6_5', name: '6.5" (Standard Android)', diagonalInches: 6.5 },
  { id: 'max_6_7', name: '6.7" (iPhone Pro Max / Plus)', diagonalInches: 6.7 },
  { id: 'ultra_6_8', name: '6.8" (Galaxy S24 Ultra)', diagonalInches: 6.8 },
];

/**
 * Calculates physical screen height in meters from diagonal size in inches.
 * Assumes modern 19.5:9 aspect ratio standard.
 */
export function getPhysicalScreenDimensions(diagonalInches: number = 6.7) {
  // Convert diagonal from inches to meters (1 inch = 0.0254 meters)
  const diagonalMeters = diagonalInches * 0.0254;

  // Aspect ratio 19.5 : 9 -> heightRatio = 19.5, widthRatio = 9
  // diagonal^2 = height^2 + width^2
  // height = diagonal * (19.5 / sqrt(19.5^2 + 9^2))
  const aspectHeight = 19.5;
  const aspectWidth = 9;
  const diagonalFactor = Math.sqrt(aspectHeight * aspectHeight + aspectWidth * aspectWidth);

  const physicalHeightMeters = diagonalMeters * (aspectHeight / diagonalFactor);
  const physicalWidthMeters = diagonalMeters * (aspectWidth / diagonalFactor);

  const window = Dimensions.get('window');
  const screenPixelHeight = window.height || 844;

  // Physical meters corresponding to 1 screen pixel
  const metersPerPixel = physicalHeightMeters / screenPixelHeight;

  return {
    diagonalInches,
    physicalHeightMeters,
    physicalHeightMm: physicalHeightMeters * 1000,
    physicalWidthMeters,
    metersPerPixel,
    screenPixelHeight,
  };
}

/**
 * Converts screen scroll pixel delta into real physical meters scrolled.
 */
export function calculatePhysicalScrollDistance(pixelDelta: number, diagonalInches: number = 6.7): number {
  const { metersPerPixel } = getPhysicalScreenDimensions(diagonalInches);
  const rawMeters = Math.abs(pixelDelta) * metersPerPixel;
  return Number(rawMeters.toFixed(4));
}
