import { useState, useEffect } from 'react';
import AsyncStorage from '@react-native-async-storage/async-storage';
import {
  ACHIEVEMENTS,
  Achievement,
  getUnlockedAchievements,
  getNextAchievement,
  checkAchievements,
} from '../utils/achievementChecker';

const STORAGE_KEY = 'scrollmeter_unlocked_achievements';

export interface AchievementsState {
  unlocked: Achievement[];
  locked: Achievement[];
  newlyUnlocked: Achievement[];
  next: Achievement | null;
  progressPercent: number;
  clearNewlyUnlocked: () => void;
}

export const useAchievements = (totalMeters: number): AchievementsState => {
  const [storedUnlocked, setStoredUnlocked] = useState<string[]>([]);
  const [newlyUnlocked, setNewlyUnlocked] = useState<Achievement[]>([]);

  useEffect(() => {
    AsyncStorage.getItem(STORAGE_KEY).then(val => {
      if (val) setStoredUnlocked(JSON.parse(val));
    });
  }, []);

  useEffect(() => {
    if (totalMeters <= 0) return;

    const newly = checkAchievements(totalMeters, storedUnlocked);
    if (newly.length > 0) {
      const newIds = newly.map(a => a.id);
      const updated = [...storedUnlocked, ...newIds];
      setStoredUnlocked(updated);
      setNewlyUnlocked(newly);
      AsyncStorage.setItem(STORAGE_KEY, JSON.stringify(updated));
    }
  }, [totalMeters, storedUnlocked]);

  const unlocked = getUnlockedAchievements(totalMeters);
  const locked = ACHIEVEMENTS.filter(a => totalMeters < a.targetMeters);
  const next = getNextAchievement(totalMeters);
  const progressPercent = next
    ? Math.min((totalMeters / next.targetMeters) * 100, 100)
    : 100;

  const clearNewlyUnlocked = () => setNewlyUnlocked([]);

  return { unlocked, locked, newlyUnlocked, next, progressPercent, clearNewlyUnlocked };
};
