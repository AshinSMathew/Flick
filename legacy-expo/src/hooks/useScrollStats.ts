import { useState, useEffect, useCallback } from 'react';
import ScrollService, { TodayStats, LifetimeStats } from '../services/ScrollNativeModule';

export interface ScrollStats {
  today: TodayStats;
  lifetime: LifetimeStats;
  phoneSize: number;
  hasOverlayPermission: boolean;
  hasAccessibilityPermission: boolean;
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

export const useScrollStats = (): ScrollStats => {
  const [today, setToday] = useState<TodayStats>(DEFAULT_TODAY);
  const [lifetime, setLifetime] = useState<LifetimeStats>(DEFAULT_LIFETIME);
  const [phoneSize, setPhoneSize] = useState<number>(6.7);
  const [hasOverlayPermission, setHasOverlayPermission] = useState<boolean>(false);
  const [hasAccessibilityPermission, setHasAccessibilityPermission] = useState<boolean>(false);
  const [isLoading, setIsLoading] = useState<boolean>(true);

  const refresh = useCallback(async () => {
    try {
      await ScrollService.refreshPermissions();
    } catch {
      // Keep existing state
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    refresh();

    const unsubscribe = ScrollService.subscribe(({ today: uToday, lifetime: uLifetime, phoneSize: uSize, hasOverlayPermission: uOverlay, hasAccessibilityPermission: uAccess }) => {
      setToday(uToday);
      setLifetime(uLifetime);
      setPhoneSize(uSize);
      setHasOverlayPermission(uOverlay);
      setHasAccessibilityPermission(uAccess);
      setIsLoading(false);
    });

    return () => {
      unsubscribe();
    };
  }, [refresh]);

  return {
    today,
    lifetime,
    phoneSize,
    hasOverlayPermission,
    hasAccessibilityPermission,
    isLoading,
    refresh,
  };
};
