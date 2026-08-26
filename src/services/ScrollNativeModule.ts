import AsyncStorage from '@react-native-async-storage/async-storage';
import { calculatePhysicalScrollDistance } from '../utils/ScreenSizeCalculator';

export interface TodayStats {
  distanceMeters: number;
  scrollCount: number;
  sessionDuration: number; // seconds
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

const STORAGE_KEYS = {
  TODAY: '@ScrollMeter:today_v4',
  LIFETIME: '@ScrollMeter:lifetime_v4',
  WEEKLY: '@ScrollMeter:weekly_v4',
  MONTHLY: '@ScrollMeter:monthly_v4',
  PHONE_SIZE: '@ScrollMeter:phone_size_v4',
  PERMISSION: '@ScrollMeter:permission_v4',
};

// ZERO DUMMY DATA — Everything starts at 0 for real data collection
const ZERO_TODAY: TodayStats = {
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

const ZERO_LIFETIME: LifetimeStats = {
  distanceMeters: 0,
  scrollCount: 0,
  sessionDuration: 0,
  videosViewed: 0,
};

type Listener = (stats: {
  today: TodayStats;
  lifetime: LifetimeStats;
  isServiceRunning: boolean;
  phoneSize: number;
  hasPermission: boolean;
}) => void;

class ScrollTrackingEngine {
  private today: TodayStats = { ...ZERO_TODAY };
  private lifetime: LifetimeStats = { ...ZERO_LIFETIME };
  private weekly: DayStats[] = [];
  private monthly: DayStats[] = [];
  private phoneSizeInches: number = 6.7;
  private hasPermissionGranted: boolean = false;
  private isTracking = true;
  private listeners: Set<Listener> = new Set();
  private timer: ReturnType<typeof setInterval> | null = null;

  constructor() {
    this.init();
  }

  private async init() {
    await this.loadData();
    this.startTimer();
  }

  private async loadData() {
    try {
      const [todayStr, lifetimeStr, weeklyStr, monthlyStr, phoneSizeStr, permissionStr] = await Promise.all([
        AsyncStorage.getItem(STORAGE_KEYS.TODAY),
        AsyncStorage.getItem(STORAGE_KEYS.LIFETIME),
        AsyncStorage.getItem(STORAGE_KEYS.WEEKLY),
        AsyncStorage.getItem(STORAGE_KEYS.MONTHLY),
        AsyncStorage.getItem(STORAGE_KEYS.PHONE_SIZE),
        AsyncStorage.getItem(STORAGE_KEYS.PERMISSION),
      ]);

      if (todayStr) this.today = { ...ZERO_TODAY, ...JSON.parse(todayStr) };
      if (lifetimeStr) this.lifetime = { ...ZERO_LIFETIME, ...JSON.parse(lifetimeStr) };
      if (phoneSizeStr) this.phoneSizeInches = parseFloat(phoneSizeStr) || 6.7;
      if (permissionStr) this.hasPermissionGranted = permissionStr === 'granted';

      if (weeklyStr) {
        this.weekly = JSON.parse(weeklyStr);
      } else {
        this.weekly = this.generateZeroWeekly();
      }

      if (monthlyStr) {
        this.monthly = JSON.parse(monthlyStr);
      } else {
        this.monthly = this.generateZeroMonthly();
      }

      this.notifyListeners();
    } catch {
      this.weekly = this.generateZeroWeekly();
      this.monthly = this.generateZeroMonthly();
    }
  }

  private async saveData() {
    try {
      await Promise.all([
        AsyncStorage.setItem(STORAGE_KEYS.TODAY, JSON.stringify(this.today)),
        AsyncStorage.setItem(STORAGE_KEYS.LIFETIME, JSON.stringify(this.lifetime)),
        AsyncStorage.setItem(STORAGE_KEYS.WEEKLY, JSON.stringify(this.weekly)),
        AsyncStorage.setItem(STORAGE_KEYS.MONTHLY, JSON.stringify(this.monthly)),
        AsyncStorage.setItem(STORAGE_KEYS.PHONE_SIZE, this.phoneSizeInches.toString()),
        AsyncStorage.setItem(STORAGE_KEYS.PERMISSION, this.hasPermissionGranted ? 'granted' : 'denied'),
      ]);
    } catch {}
  }

  private generateZeroWeekly(): DayStats[] {
    const days = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
    return days.map((day) => ({
      date: day,
      distanceMeters: 0,
      scrollCount: 0,
      instagramDistance: 0,
      youtubeDistance: 0,
      tiktokDistance: 0,
    }));
  }

  private generateZeroMonthly(): DayStats[] {
    const weeks = ['W1', 'W2', 'W3', 'W4'];
    return weeks.map((w) => ({
      date: w,
      distanceMeters: 0,
      scrollCount: 0,
      instagramDistance: 0,
      youtubeDistance: 0,
      tiktokDistance: 0,
    }));
  }

  private startTimer() {
    if (this.timer) clearInterval(this.timer);
    this.timer = setInterval(() => {
      if (this.isTracking && this.hasPermissionGranted) {
        this.today.sessionDuration += 1;
        this.lifetime.sessionDuration += 1;
        this.notifyListeners();
      }
    }, 1000);
  }

  public recordScrollGesture(pixelDelta: number, app: 'instagram' | 'youtube' | 'tiktok' = 'instagram'): number {
    if (!this.isTracking) return 0;

    const realMeters = calculatePhysicalScrollDistance(pixelDelta, this.phoneSizeInches);
    if (realMeters > 0.0001) {
      this.addScrollDistance(realMeters, 1, app);
    }
    return realMeters;
  }

  public addScrollDistance(meters: number, scrollCountDelta = 1, app: 'instagram' | 'youtube' | 'tiktok' = 'instagram') {
    const roundedMeters = Number(meters.toFixed(3));

    this.today.distanceMeters = Number((this.today.distanceMeters + roundedMeters).toFixed(2));
    this.today.scrollCount += scrollCountDelta;
    this.today.videosViewed = Math.floor(this.today.scrollCount / 4);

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

    this.lifetime.distanceMeters = Number((this.lifetime.distanceMeters + roundedMeters).toFixed(2));
    this.lifetime.scrollCount += scrollCountDelta;
    this.lifetime.videosViewed = Math.floor(this.lifetime.scrollCount / 4);

    this.notifyListeners();
    this.saveData();
  }

  public setPhoneSize(sizeInches: number) {
    this.phoneSizeInches = sizeInches;
    this.saveData();
    this.notifyListeners();
  }

  public getPhoneSize(): number {
    return this.phoneSizeInches;
  }

  public async setPermission(granted: boolean) {
    this.hasPermissionGranted = granted;
    await this.saveData();
    this.notifyListeners();
  }

  public getPermissionStatus(): boolean {
    return this.hasPermissionGranted;
  }

  public subscribe(listener: Listener): () => void {
    this.listeners.add(listener);
    listener({
      today: { ...this.today },
      lifetime: { ...this.lifetime },
      isServiceRunning: this.isTracking,
      phoneSize: this.phoneSizeInches,
      hasPermission: this.hasPermissionGranted,
    });
    return () => {
      this.listeners.delete(listener);
    };
  }

  private notifyListeners() {
    this.listeners.forEach((listener) => {
      listener({
        today: { ...this.today },
        lifetime: { ...this.lifetime },
        isServiceRunning: this.isTracking,
        phoneSize: this.phoneSizeInches,
        hasPermission: this.hasPermissionGranted,
      });
    });
  }

  public resetStatistics = async (): Promise<boolean> => {
    this.today = { ...ZERO_TODAY };
    this.lifetime = { ...ZERO_LIFETIME };
    this.weekly = this.generateZeroWeekly();
    this.monthly = this.generateZeroMonthly();

    await this.saveData();
    this.notifyListeners();
    return true;
  };

  public isServiceRunning = async (): Promise<boolean> => {
    return this.isTracking;
  };

  public isAccessibilityEnabled = async (): Promise<boolean> => {
    return this.hasPermissionGranted;
  };

  public getTodayStats = async (): Promise<TodayStats> => ({ ...this.today });
  public getLifetimeStats = async (): Promise<LifetimeStats> => ({ ...this.lifetime });
  public getWeeklyStats = async (): Promise<DayStats[]> => [...this.weekly];
  public getMonthlyStats = async (): Promise<DayStats[]> => [...this.monthly];
}

export const ScrollService = new ScrollTrackingEngine();
export default ScrollService;
