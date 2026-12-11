import { NativeModules, Platform } from 'react-native';
import AsyncStorage from '@react-native-async-storage/async-storage';
import { calculatePhysicalScrollDistance } from '../utils/ScreenSizeCalculator';

const { ScrollMeterModule } = NativeModules;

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

const STORAGE_KEYS = {
  TODAY: '@ScrollMeter:today_v5',
  LIFETIME: '@ScrollMeter:lifetime_v5',
  PHONE_SIZE: '@ScrollMeter:phone_size_v5',
};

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
  phoneSize: number;
  hasOverlayPermission: boolean;
  hasAccessibilityPermission: boolean;
}) => void;

class ScrollTrackingEngine {
  private today: TodayStats = { ...ZERO_TODAY };
  private lifetime: LifetimeStats = { ...ZERO_LIFETIME };
  private phoneSizeInches: number = 6.7;
  private hasOverlayPermissionGranted = false;
  private hasAccessibilityPermissionGranted = false;
  private listeners: Set<Listener> = new Set();

  constructor() {
    this.init();
  }

  private async init() {
    await this.loadData();
    await this.refreshPermissions();
  }

  private async loadData() {
    try {
      const [todayStr, lifetimeStr, phoneSizeStr] = await Promise.all([
        AsyncStorage.getItem(STORAGE_KEYS.TODAY),
        AsyncStorage.getItem(STORAGE_KEYS.LIFETIME),
        AsyncStorage.getItem(STORAGE_KEYS.PHONE_SIZE),
      ]);

      if (todayStr) this.today = { ...ZERO_TODAY, ...JSON.parse(todayStr) };
      if (lifetimeStr) this.lifetime = { ...ZERO_LIFETIME, ...JSON.parse(lifetimeStr) };
      if (phoneSizeStr) this.phoneSizeInches = parseFloat(phoneSizeStr) || 6.7;

      this.notifyListeners();
    } catch {}
  }

  private async saveData() {
    try {
      await Promise.all([
        AsyncStorage.setItem(STORAGE_KEYS.TODAY, JSON.stringify(this.today)),
        AsyncStorage.setItem(STORAGE_KEYS.LIFETIME, JSON.stringify(this.lifetime)),
        AsyncStorage.setItem(STORAGE_KEYS.PHONE_SIZE, this.phoneSizeInches.toString()),
      ]);
    } catch {}
  }

  public async refreshPermissions() {
    if (Platform.OS === 'android' && ScrollMeterModule) {
      try {
        const overlay = await ScrollMeterModule.checkOverlayPermission();
        const accessibility = await ScrollMeterModule.checkAccessibilityPermission();
        this.hasOverlayPermissionGranted = !!overlay;
        this.hasAccessibilityPermissionGranted = !!accessibility;
      } catch {
        this.hasOverlayPermissionGranted = false;
        this.hasAccessibilityPermissionGranted = false;
      }
    } else {
      this.hasOverlayPermissionGranted = true;
      this.hasAccessibilityPermissionGranted = true;
    }
    this.notifyListeners();
  }

  public requestOverlayPermission() {
    if (Platform.OS === 'android' && ScrollMeterModule) {
      ScrollMeterModule.requestOverlayPermission();
    }
  }

  public requestAccessibilityPermission() {
    if (Platform.OS === 'android' && ScrollMeterModule) {
      ScrollMeterModule.requestAccessibilityPermission();
    }
  }

  public startOverlayService() {
    if (Platform.OS === 'android' && ScrollMeterModule) {
      ScrollMeterModule.startOverlayService();
    }
  }

  public stopOverlayService() {
    if (Platform.OS === 'android' && ScrollMeterModule) {
      ScrollMeterModule.stopOverlayService();
    }
  }

  public recordScrollGesture(pixelDelta: number, app: 'instagram' | 'youtube' | 'tiktok' = 'instagram'): number {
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

  public subscribe(listener: Listener): () => void {
    this.listeners.add(listener);
    listener({
      today: { ...this.today },
      lifetime: { ...this.lifetime },
      phoneSize: this.phoneSizeInches,
      hasOverlayPermission: this.hasOverlayPermissionGranted,
      hasAccessibilityPermission: this.hasAccessibilityPermissionGranted,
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
        phoneSize: this.phoneSizeInches,
        hasOverlayPermission: this.hasOverlayPermissionGranted,
        hasAccessibilityPermission: this.hasAccessibilityPermissionGranted,
      });
    });
  }

  public resetStatistics = async (): Promise<boolean> => {
    this.today = { ...ZERO_TODAY };
    this.lifetime = { ...ZERO_LIFETIME };
    await this.saveData();
    this.notifyListeners();
    return true;
  };
}

export const ScrollService = new ScrollTrackingEngine();
export default ScrollService;
