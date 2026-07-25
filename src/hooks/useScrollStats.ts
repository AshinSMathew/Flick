import { useState, useEffect, useCallback } from 'react';
import ScrollService, { TodayStats, LifetimeStats, DayStats } from '../services/ScrollNativeModule';

export interface ScrollStats {
  today: TodayStats;
  lifetime: LifetimeStats;
  weekly: DayStats[];
  monthly: DayStats[];
  isServiceRunning: boolean;
  isAccessibilityEnabled: boolean;
  isLoading: boolean;
  refresh: () => Promise<void>;
}

const DEFAULT_TODAY: TodayStats = {
  distanceMeters: 0,
  scrollCount: 0,
  sessionDuration: 0,
  videosViewed: 0,
  instagramDistance: 0,
  youtubeDistance: 0,
  tiktokDistance: 0,
  instagramScrolls: 0,
  youtubeScrolls: 0,
  tiktokScrolls: 0,
};

const DEFAULT_LIFETIME: LifetimeStats = {
  distanceMeters: 0,
  scrollCount: 0,
  sessionDuration: 0,
  videosViewed: 0,
};

export const useScrollStats = (refreshInterval = 5000): ScrollStats => {
  const [today, setToday] = useState<TodayStats>(DEFAULT_TODAY);
  const [lifetime, setLifetime] = useState<LifetimeStats>(DEFAULT_LIFETIME);
  const [weekly, setWeekly] = useState<DayStats[]>([]);
  const [monthly, setMonthly] = useState<DayStats[]>([]);
  const [isServiceRunning, setServiceRunning] = useState(false);
  const [isAccessibilityEnabled, setAccessibilityEnabled] = useState(false);
  const [isLoading, setIsLoading] = useState(true);

  const refresh = useCallback(async () => {
    try {
      const [
        todayData,
        lifetimeData,
        weeklyData,
        monthlyData,
        running,
        accessibility,
      ] = await Promise.all([
        ScrollService.getTodayStats(),
        ScrollService.getLifetimeStats(),
        ScrollService.getWeeklyStats(),
        ScrollService.getMonthlyStats(),
        ScrollService.isServiceRunning(),
        ScrollService.isAccessibilityEnabled(),
      ]);

      setToday(todayData);
      setLifetime(lifetimeData);
      setWeekly(weeklyData);
      setMonthly(monthlyData);
      setServiceRunning(running);
      setAccessibilityEnabled(accessibility);
    } catch (e) {
      // Keep existing state on error
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    refresh();
    const interval = setInterval(refresh, refreshInterval);
    return () => clearInterval(interval);
  }, [refresh, refreshInterval]);

  return {
    today,
    lifetime,
    weekly,
    monthly,
    isServiceRunning,
    isAccessibilityEnabled,
    isLoading,
    refresh,
  };
};
