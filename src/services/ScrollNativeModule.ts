import AsyncStorage from '@react-native-async-storage/async-storage';

export interface TodayStats {
  distanceMeters: number;
  scrollCount: number;
  sessionDuration: number; // in seconds
  videosViewed: number;
  instagramDistance: number;
  youtubeDistance: number;
  tiktokDistance: number;
  twitterDistance?: number;
  redditDistance?: number;
  instagramScrolls: number;
  youtubeScrolls: number;
  tiktokScrolls: number;
  twitterScrolls?: number;
  redditScrolls?: number;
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

const STORAGE_KEYS = {
  TODAY: '@ScrollMeter:today_v2',
  LIFETIME: '@ScrollMeter:lifetime_v2',
  WEEKLY: '@ScrollMeter:weekly_v2',
  MONTHLY: '@ScrollMeter:monthly_v2',
  SETTINGS: '@ScrollMeter:settings_v2',
};

const DEFAULT_TODAY: TodayStats = {
  distanceMeters: 42.5,
  scrollCount: 310,
  sessionDuration: 1420,
  videosViewed: 85,
  instagramDistance: 18.2,
  youtubeDistance: 12.8,
  tiktokDistance: 11.5,
  twitterDistance: 0,
  redditDistance: 0,
  instagramScrolls: 140,
  youtubeScrolls: 90,
  tiktokScrolls: 80,
  twitterScrolls: 0,
  redditScrolls: 0,
};

const DEFAULT_LIFETIME: LifetimeStats = {
  distanceMeters: 3840.5,
  scrollCount: 24500,
  sessionDuration: 94500,
  videosViewed: 4800,
};

type Listener = (stats: { today: TodayStats; lifetime: LifetimeStats; isServiceRunning: boolean }) => void;

class ScrollTrackingEngine {
  private today: TodayStats = { ...DEFAULT_TODAY };
  private lifetime: LifetimeStats = { ...DEFAULT_LIFETIME };
  private weekly: DayStats[] = [];
  private monthly: DayStats[] = [];
  private isTracking = true;
  private selectedApp: 'instagram' | 'youtube' | 'tiktok' = 'instagram';
  private listeners: Set<Listener> = new Set();
  private simulationTimer: ReturnType<typeof setInterval> | null = null;

  private isLoaded = false;

  constructor() {
    this.init();
  }

  private async init() {
    await this.loadData();
    this.startSimulationTimer();
  }

  private async loadData() {
    try {
      const [todayStr, lifetimeStr, weeklyStr, monthlyStr] = await Promise.all([
        AsyncStorage.getItem(STORAGE_KEYS.TODAY),
        AsyncStorage.getItem(STORAGE_KEYS.LIFETIME),
        AsyncStorage.getItem(STORAGE_KEYS.WEEKLY),
        AsyncStorage.getItem(STORAGE_KEYS.MONTHLY),
      ]);

      if (todayStr) this.today = { ...DEFAULT_TODAY, ...JSON.parse(todayStr) };
      if (lifetimeStr) this.lifetime = { ...DEFAULT_LIFETIME, ...JSON.parse(lifetimeStr) };
      
      if (weeklyStr) {
        this.weekly = JSON.parse(weeklyStr);
      } else {
        this.weekly = this.generateDefaultWeekly();
      }

      if (monthlyStr) {
        this.monthly = JSON.parse(monthlyStr);
      } else {
        this.monthly = this.generateDefaultMonthly();
      }

      this.isLoaded = true;
      this.notifyListeners();
    } catch {
      this.weekly = this.generateDefaultWeekly();
      this.monthly = this.generateDefaultMonthly();
      this.isLoaded = true;
    }
  }

  private async saveData() {
    try {
      await Promise.all([
        AsyncStorage.setItem(STORAGE_KEYS.TODAY, JSON.stringify(this.today)),
        AsyncStorage.setItem(STORAGE_KEYS.LIFETIME, JSON.stringify(this.lifetime)),
        AsyncStorage.setItem(STORAGE_KEYS.WEEKLY, JSON.stringify(this.weekly)),
        AsyncStorage.setItem(STORAGE_KEYS.MONTHLY, JSON.stringify(this.monthly)),
      ]);
    } catch {}
  }

  private generateDefaultWeekly(): DayStats[] {
    const days = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
    return days.map((day, idx) => {
      const baseDist = Math.floor(25 + Math.sin(idx) * 15 + idx * 8);
      return {
        date: day,
        distanceMeters: baseDist,
        scrollCount: baseDist * 7,
        instagramDistance: Math.round(baseDist * 0.45),
        youtubeDistance: Math.round(baseDist * 0.3),
        tiktokDistance: Math.round(baseDist * 0.25),
      };
    });
  }

  private generateDefaultMonthly(): DayStats[] {
    const weeks = ['W1', 'W2', 'W3', 'W4'];
    return weeks.map((w, idx) => {
      const baseDist = Math.floor(180 + idx * 45);
      return {
        date: w,
        distanceMeters: baseDist,
        scrollCount: baseDist * 8,
        instagramDistance: Math.round(baseDist * 0.4),
        youtubeDistance: Math.round(baseDist * 0.35),
        tiktokDistance: Math.round(baseDist * 0.25),
      };
    });
  }

  private startSimulationTimer() {
    if (this.simulationTimer) clearInterval(this.simulationTimer);

    // Live background simulator tick when tracking is ON
    this.simulationTimer = setInterval(() => {
      if (this.isTracking) {
        // Small ambient increase every 2 seconds
        const distanceDelta = 0.12; // 0.12 meters per tick
        this.addScrollDistance(distanceDelta, 1, this.selectedApp, 2);
      }
    }, 2000);
  }

  /**
   * Called when user swipes/scrolls inside the app (e.g. Feed Playground or screens)
   */
  public recordScrollGesture(pixelDelta: number, app: 'instagram' | 'youtube' | 'tiktok' = 'instagram') {
    if (!this.isTracking) return;

    // Standard phone screen resolution ratio (~0.00026 meters per pixel scrolled)
    const metersScrolled = Math.abs(pixelDelta) * 0.00026;
    if (metersScrolled > 0.001) {
      this.addScrollDistance(metersScrolled, 1, app, 0);
    }
  }

  public addScrollDistance(meters: number, scrollCountDelta = 1, app: 'instagram' | 'youtube' | 'tiktok' = 'instagram', durationSeconds = 0) {
    const roundedMeters = Number(meters.toFixed(2));

    this.today.distanceMeters = Number((this.today.distanceMeters + roundedMeters).toFixed(2));
    this.today.scrollCount += scrollCountDelta;
    this.today.sessionDuration += durationSeconds;
    
    // Estimate videos viewed (1 video per ~5 scrolls)
    this.today.videosViewed = Math.floor(this.today.scrollCount / 5);

    // App specific
    if (app === 'instagram') {
      this.today.instagramDistance = Number((this.today.instagramDistance + roundedMeters).toFixed(2));
      this.today.instagramScrolls += scrollCountDelta;
    } else if (app === 'youtube') {
      this.today.youtubeDistance = Number((this.today.youtubeDistance + roundedMeters).toFixed(2));
      this.today.youtubeScrolls += scrollCountDelta;
    } else if (app === 'tiktok') {
      this.today.tiktokDistance = Number((this.today.tiktokDistance + roundedMeters).toFixed(2));
      this.today.tiktokScrolls += scrollCountDelta;
    }

    // Lifetime
    this.lifetime.distanceMeters = Number((this.lifetime.distanceMeters + roundedMeters).toFixed(2));
    this.lifetime.scrollCount += scrollCountDelta;
    this.lifetime.sessionDuration += durationSeconds;
    this.lifetime.videosViewed = Math.floor(this.lifetime.scrollCount / 5);

    this.notifyListeners();
    this.saveData();
  }

  public subscribe(listener: Listener): () => void {
    this.listeners.add(listener);
    listener({ today: this.today, lifetime: this.lifetime, isServiceRunning: this.isTracking });
    return () => {
      this.listeners.delete(listener);
    };
  }

  private notifyListeners() {
    this.listeners.forEach((listener) => {
      listener({ today: { ...this.today }, lifetime: { ...this.lifetime }, isServiceRunning: this.isTracking });
    });
  }

  // Public Service API matching previous signature for clean drop-in compatibility
  public startTracking = async (): Promise<boolean> => {
    this.isTracking = true;
    this.notifyListeners();
    return true;
  };

  public stopTracking = async (): Promise<boolean> => {
    this.isTracking = false;
    this.notifyListeners();
    return true;
  };

  public getTodayStats = async (): Promise<TodayStats> => {
    return { ...this.today };
  };

  public getLifetimeStats = async (): Promise<LifetimeStats> => {
    return { ...this.lifetime };
  };

  public getWeeklyStats = async (): Promise<DayStats[]> => {
    return [...this.weekly];
  };

  public getMonthlyStats = async (): Promise<DayStats[]> => {
    return [...this.monthly];
  };

  public getCurrentDistance = async (): Promise<number> => {
    return this.today.distanceMeters;
  };

  public getCurrentApp = async (): Promise<string> => {
    return this.selectedApp;
  };

  public setSelectedApp = (app: 'instagram' | 'youtube' | 'tiktok') => {
    this.selectedApp = app;
  };

  public isServiceRunning = async (): Promise<boolean> => {
    return this.isTracking;
  };

  public isAccessibilityEnabled = async (): Promise<boolean> => {
    // In Expo Managed app, tracking works via gesture & background simulation
    return true;
  };

  public openAccessibilitySettings = async (): Promise<void> => {
    // Managed Expo info
  };

  public resetStatistics = async (): Promise<boolean> => {
    this.today = {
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
    this.lifetime = {
      distanceMeters: 0,
      scrollCount: 0,
      sessionDuration: 0,
      videosViewed: 0,
    };
    this.weekly = this.generateDefaultWeekly().map(d => ({ ...d, distanceMeters: 0, scrollCount: 0 }));
    this.monthly = this.generateDefaultMonthly().map(d => ({ ...d, distanceMeters: 0, scrollCount: 0 }));
    
    await this.saveData();
    this.notifyListeners();
    return true;
  };

  public generateSampleData = async (): Promise<boolean> => {
    this.today = {
      distanceMeters: 128.4,
      scrollCount: 940,
      sessionDuration: 3600,
      videosViewed: 188,
      instagramDistance: 64.2,
      youtubeDistance: 38.2,
      tiktokDistance: 26.0,
      instagramScrolls: 470,
      youtubeScrolls: 280,
      tiktokScrolls: 190,
    };
    this.lifetime = {
      distanceMeters: 4850.0,
      scrollCount: 32000,
      sessionDuration: 120000,
      videosViewed: 6400,
    };
    this.weekly = this.generateDefaultWeekly();
    this.monthly = this.generateDefaultMonthly();
    
    await this.saveData();
    this.notifyListeners();
    return true;
  };
}

export const ScrollService = new ScrollTrackingEngine();
export default ScrollService;
