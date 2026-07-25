export interface Comparison {
  id: string;
  name: string;
  description: string;
  icon: string;
  heightMeters: number;
  category: 'building' | 'landmark' | 'nature' | 'space';
}

export const COMPARISONS: Comparison[] = [
  {
    id: 'human',
    name: 'Human Height',
    description: 'Average human height',
    icon: '🧍',
    heightMeters: 1.7,
    category: 'nature',
  },
  {
    id: 'basketball_hoop',
    name: 'Basketball Hoop',
    description: 'Standard NBA hoop height',
    icon: '🏀',
    heightMeters: 3.05,
    category: 'landmark',
  },
  {
    id: 'statue_of_liberty',
    name: 'Statue of Liberty',
    description: 'From base to torch tip',
    icon: '🗽',
    heightMeters: 93,
    category: 'landmark',
  },
  {
    id: 'eiffel_tower',
    name: 'Eiffel Tower',
    description: 'Paris, France',
    icon: '🗼',
    heightMeters: 330,
    category: 'landmark',
  },
  {
    id: 'burj_khalifa',
    name: 'Burj Khalifa',
    description: "World's tallest building",
    icon: '🏙️',
    heightMeters: 828,
    category: 'building',
  },
  {
    id: 'everest',
    name: 'Mount Everest',
    description: "Earth's highest peak",
    icon: '🏔️',
    heightMeters: 8_849,
    category: 'nature',
  },
  {
    id: 'karman_line',
    name: 'Kármán Line',
    description: 'Edge of space (100 km)',
    icon: '🚀',
    heightMeters: 100_000,
    category: 'space',
  },
  {
    id: 'moon',
    name: 'Distance to Moon',
    description: '384,400 km away',
    icon: '🌕',
    heightMeters: 384_400_000,
    category: 'space',
  },
];

export interface WalkingStats {
  steps: number;
  calories: number;
  walkingKm: number;
  walkingHours: number;
}

export const getWalkingEquivalent = (meters: number): WalkingStats => ({
  steps: Math.round(meters / 0.76),
  calories: Math.round((meters / 1000) * 60),
  walkingKm: Math.round(meters / 10) / 100,
  walkingHours: Math.round((meters / 1000 / 5) * 10) / 10, // 5 km/h
});

export const getRelevantComparisons = (meters: number): Comparison[] => {
  // Show things you've surpassed and the next one
  const passed = COMPARISONS.filter(c => meters >= c.heightMeters);
  const next = COMPARISONS.find(c => meters < c.heightMeters);

  const shown = passed.slice(-3); // Last 3 passed
  if (next) shown.push(next);
  return shown;
};

export const getComparisonPercent = (meters: number, target: number): number =>
  Math.min((meters / target) * 100, 100);

export const appDisplayName = (pkg: string): string => {
  const map: Record<string, string> = {
    'com.instagram.android': 'Instagram',
    'com.google.android.youtube': 'YouTube',
    'com.zhiliaoapp.musically': 'TikTok',
  };
  return map[pkg] ?? pkg;
};
