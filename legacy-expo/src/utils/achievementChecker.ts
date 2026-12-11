export interface Achievement {
  id: string;
  title: string;
  description: string;
  icon: string;
  targetMeters: number;
  color: string[];
  unlockedAt?: number; // epoch ms
}

export const ACHIEVEMENTS: Achievement[] = [
  {
    id: 'first_100m',
    title: 'First Steps',
    description: 'Scrolled 100 meters — you\'ve begun the journey!',
    icon: '👣',
    targetMeters: 100,
    color: ['#6366F1', '#818CF8'],
  },
  {
    id: 'first_km',
    title: '1 KM Scroller',
    description: 'Scrolled your first full kilometer!',
    icon: '🏃',
    targetMeters: 1_000,
    color: ['#22D3EE', '#6366F1'],
  },
  {
    id: 'ten_km',
    title: '10 KM Club',
    description: '10 km scrolled. That\'s a solid morning jog!',
    icon: '🏅',
    targetMeters: 10_000,
    color: ['#10B981', '#22D3EE'],
  },
  {
    id: 'marathon',
    title: 'Marathon Scroller',
    description: '42.2 km — a full marathon scrolled!',
    icon: '🏆',
    targetMeters: 42_195,
    color: ['#F59E0B', '#EF4444'],
  },
  {
    id: 'eiffel_tower',
    title: 'Eiffel Tower',
    description: 'Scrolled the height of the Eiffel Tower (330m)!',
    icon: '🗼',
    targetMeters: 330,
    color: ['#F59E0B', '#FCD34D'],
  },
  {
    id: 'burj_khalifa',
    title: 'Burj Khalifa',
    description: 'Reached the height of the world\'s tallest building (828m)!',
    icon: '🏙️',
    targetMeters: 828,
    color: ['#818CF8', '#22D3EE'],
  },
  {
    id: 'everest',
    title: 'Everest Climber',
    description: '8,849 m — you\'ve virtually climbed Mount Everest!',
    icon: '🏔️',
    targetMeters: 8_849,
    color: ['#94A3B8', '#F1F5F9'],
  },
  {
    id: 'hundred_km',
    title: 'Century Scroller',
    description: '100 km scrolled. You\'re on another level!',
    icon: '💯',
    targetMeters: 100_000,
    color: ['#EF4444', '#F59E0B'],
  },
  {
    id: 'around_india',
    title: 'Around India',
    description: 'Virtually circumnavigated India\'s coast (15,200 km)!',
    icon: '🇮🇳',
    targetMeters: 15_200_000,
    color: ['#F97316', '#EF4444'],
  },
  {
    id: 'around_earth',
    title: 'Around the Earth',
    description: '40,075 km — you\'ve scrolled around the globe!',
    icon: '🌍',
    targetMeters: 40_075_000,
    color: ['#22D3EE', '#10B981'],
  },
];

export const checkAchievements = (
  totalMeters: number,
  alreadyUnlocked: string[]
): Achievement[] => {
  return ACHIEVEMENTS.filter(
    a => totalMeters >= a.targetMeters && !alreadyUnlocked.includes(a.id)
  );
};

export const getUnlockedAchievements = (totalMeters: number): Achievement[] =>
  ACHIEVEMENTS.filter(a => totalMeters >= a.targetMeters);

export const getNextAchievement = (totalMeters: number): Achievement | null => {
  const next = ACHIEVEMENTS.find(a => totalMeters < a.targetMeters);
  return next ?? null;
};
