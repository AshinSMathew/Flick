import { NativeModules, NativeEventEmitter } from 'react-native';

const { ScrollModule } = NativeModules;

export interface TodayStats {
  distanceMeters: number;
  scrollCount: number;
  sessionDuration: number;
  videosViewed: number;
  instagramDistance: number;
  youtubeDistance: number;
  tiktokDistance: number;
  instagramScrolls: number;
  youtubeScrolls: number;
  tiktokScrolls: number;
}

export interface LifetimeStats {
  distanceMeters: number;
  scrollCount: number;
  sessionDuration: number;
  videosViewed: number;
}

export interface DayStats {
  date: string;
  distanceMeters: number;
  scrollCount: number;
  instagramDistance: number;
  youtubeDistance: number;
  tiktokDistance: number;
}

const defaultToday: TodayStats = {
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

export const ScrollService = {
  startTracking: async (): Promise<boolean> => {
    if (!ScrollModule) return false;
    try {
      return await ScrollModule.startTracking();
    } catch {
      return false;
    }
  },

  stopTracking: async (): Promise<boolean> => {
    if (!ScrollModule) return false;
    try {
      return await ScrollModule.stopTracking();
    } catch {
      return false;
    }
  },

  getTodayStats: async (): Promise<TodayStats> => {
    if (!ScrollModule) return defaultToday;
    try {
      return await ScrollModule.getTodayStats();
    } catch {
      return defaultToday;
    }
  },

  getLifetimeStats: async (): Promise<LifetimeStats> => {
    if (!ScrollModule) {
      return { distanceMeters: 0, scrollCount: 0, sessionDuration: 0, videosViewed: 0 };
    }
    try {
      return await ScrollModule.getLifetimeStats();
    } catch {
      return { distanceMeters: 0, scrollCount: 0, sessionDuration: 0, videosViewed: 0 };
    }
  },

  getWeeklyStats: async (): Promise<DayStats[]> => {
    if (!ScrollModule) return [];
    try {
      return await ScrollModule.getWeeklyStats();
    } catch {
      return [];
    }
  },

  getMonthlyStats: async (): Promise<DayStats[]> => {
    if (!ScrollModule) return [];
    try {
      return await ScrollModule.getMonthlyStats();
    } catch {
      return [];
    }
  },

  getCurrentDistance: async (): Promise<number> => {
    if (!ScrollModule) return 0;
    try {
      return await ScrollModule.getCurrentDistance();
    } catch {
      return 0;
    }
  },

  getCurrentApp: async (): Promise<string> => {
    if (!ScrollModule) return '';
    try {
      return await ScrollModule.getCurrentApp();
    } catch {
      return '';
    }
  },

  isServiceRunning: async (): Promise<boolean> => {
    if (!ScrollModule) return false;
    try {
      return await ScrollModule.isServiceRunning();
    } catch {
      return false;
    }
  },

  isAccessibilityEnabled: async (): Promise<boolean> => {
    if (!ScrollModule) return false;
    try {
      return await ScrollModule.isAccessibilityEnabled();
    } catch {
      return false;
    }
  },

  openAccessibilitySettings: async (): Promise<void> => {
    if (!ScrollModule) return;
    try {
      await ScrollModule.openAccessibilitySettings();
    } catch {}
  },

  resetStatistics: async (): Promise<boolean> => {
    if (!ScrollModule) return false;
    try {
      return await ScrollModule.resetStatistics();
    } catch {
      return false;
    }
  },
};

export default ScrollService;
