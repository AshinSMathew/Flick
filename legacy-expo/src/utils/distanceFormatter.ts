// Utility functions for formatting scroll distance values

export const formatDistance = (meters: number): { value: string; unit: string } => {
  if (meters >= 1_000_000) {
    return { value: (meters / 1_000_000).toFixed(2), unit: 'Mm' };
  }
  if (meters >= 1_000) {
    return { value: (meters / 1_000).toFixed(2), unit: 'km' };
  }
  return { value: meters.toFixed(1), unit: 'm' };
};

export const formatDistanceShort = (meters: number): string => {
  if (meters >= 1_000_000) return `${(meters / 1_000_000).toFixed(1)}Mm`;
  if (meters >= 1_000) return `${(meters / 1_000).toFixed(2)}km`;
  return `${meters.toFixed(0)}m`;
};

export const formatScrollCount = (count: number): string => {
  if (count >= 1_000_000) return `${(count / 1_000_000).toFixed(1)}M`;
  if (count >= 1_000) return `${(count / 1_000).toFixed(1)}K`;
  return count.toString();
};

export const formatDuration = (ms: number): string => {
  const totalSeconds = Math.floor(ms / 1000);
  const hours = Math.floor(totalSeconds / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);

  if (hours > 0) return `${hours}h ${minutes}m`;
  return `${minutes}m`;
};

export const formatDurationLong = (ms: number): string => {
  const totalSeconds = Math.floor(ms / 1000);
  const hours = Math.floor(totalSeconds / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;

  if (hours > 0) return `${hours}h ${minutes}m ${seconds}s`;
  if (minutes > 0) return `${minutes}m ${seconds}s`;
  return `${seconds}s`;
};

export const metersToSteps = (meters: number): number => {
  // Average step = 0.76m
  return Math.round(meters / 0.76);
};

export const metersToCalories = (meters: number): number => {
  // ~60 calories per km walking
  return Math.round((meters / 1000) * 60);
};

export const getProgressPercent = (current: number, target: number): number => {
  if (target <= 0) return 0;
  return Math.min((current / target) * 100, 100);
};

export const dayLabel = (dateStr: string): string => {
  const date = new Date(dateStr);
  return date.toLocaleDateString('en-US', { weekday: 'short' });
};
