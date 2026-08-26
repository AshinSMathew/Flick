import React, { useEffect, useRef, useState } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  Animated,
  RefreshControl,
  StatusBar,
  Dimensions,
  TouchableOpacity,
  NativeSyntheticEvent,
  NativeScrollEvent,
} from 'react-native';
import { LinearGradient } from 'expo-linear-gradient';
import * as Haptics from 'expo-haptics';
import { Colors } from '../assets/colors';
import { Typography } from '../assets/typography';
import { useScrollStats } from '../hooks/useScrollStats';
import { useAchievements } from '../hooks/useAchievements';
import StatCard from '../components/StatCard';
import ScrollService from '../services/ScrollTrackingService';
import {
  formatDistance,
  formatScrollCount,
  formatDuration,
  metersToSteps,
} from '../utils/distanceFormatter';

const { width } = Dimensions.get('window');

const APP_META: Record<string, { name: string; icon: string; color: string }> = {
  instagram: { name: 'Instagram', icon: '📸', color: Colors.instagram },
  youtube: { name: 'YouTube', icon: '▶️', color: Colors.youtube },
  tiktok: { name: 'TikTok', icon: '🎵', color: Colors.tiktok },
};

const SAMPLE_POSTS = [
  { id: '1', title: '🔥 Viral Reel: Everest Expedition 2026', tag: 'Instagram', color: '#E1306C' },
  { id: '2', title: '⚡ YouTube Short: React Native Expo Masterclass', tag: 'YouTube', color: '#FF0000' },
  { id: '3', title: '🎶 TikTok Trend: 10,000 Scroll Challenge', tag: 'TikTok', color: '#00F2FE' },
  { id: '4', title: '📸 Sunset photography tips in 30 seconds', tag: 'Instagram', color: '#833AB4' },
  { id: '5', title: '🚀 Building Mobile Apps without Cables', tag: 'YouTube', color: '#FF0000' },
  { id: '6', title: '✨ Daily Digital Wellbeing & Scroll Meter', tag: 'TikTok', color: '#00CEC9' },
];

export default function HomeScreen() {
  const { today, lifetime, isServiceRunning, isLoading, refresh } = useScrollStats();
  const { unlocked, next } = useAchievements(lifetime.distanceMeters);
  const [activeApp, setActiveApp] = useState<'instagram' | 'youtube' | 'tiktok'>('instagram');

  const pulseAnim = useRef(new Animated.Value(1)).current;
  const fadeAnim = useRef(new Animated.Value(0)).current;
  const lastY = useRef(0);

  useEffect(() => {
    Animated.timing(fadeAnim, { toValue: 1, duration: 600, useNativeDriver: true }).start();

    if (isServiceRunning) {
      Animated.loop(
        Animated.sequence([
          Animated.timing(pulseAnim, { toValue: 1.05, duration: 1200, useNativeDriver: true }),
          Animated.timing(pulseAnim, { toValue: 1, duration: 1200, useNativeDriver: true }),
        ])
      ).start();
    }
  }, [isServiceRunning, fadeAnim, pulseAnim]);

  const toggleTracking = async () => {
    Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Medium);
    if (isServiceRunning) {
      await ScrollService.stopTracking();
    } else {
      await ScrollService.startTracking();
    }
    refresh();
  };

  const handleAppSelect = (app: 'instagram' | 'youtube' | 'tiktok') => {
    Haptics.selectionAsync();
    setActiveApp(app);
    ScrollService.setSelectedApp(app);
  };

  const handlePlaygroundScroll = (e: NativeSyntheticEvent<NativeScrollEvent>) => {
    const currentY = e.nativeEvent.contentOffset.y;
    const delta = Math.abs(currentY - lastY.current);
    if (delta > 5) {
      ScrollService.recordScrollGesture(delta, activeApp);
      lastY.current = currentY;
    }
  };

  const { value: distVal, unit: distUnit } = formatDistance(today.distanceMeters);
  const lifetimeFmt = formatDistance(lifetime.distanceMeters);

  return (
    <View style={styles.root}>
      <StatusBar barStyle="light-content" backgroundColor={Colors.bg} />
      <ScrollView
        showsVerticalScrollIndicator={false}
        refreshControl={
          <RefreshControl refreshing={isLoading} onRefresh={refresh} tintColor={Colors.primary} />
        }
        contentContainerStyle={styles.scrollContent}
      >
        {/* Header */}
        <LinearGradient
          colors={['#0F0F22', '#09090F']}
          style={styles.header}
        >
          <View style={styles.headerRow}>
            <View>
              <Text style={[Typography.label, styles.greeting]}>Live Tracking Ready 📱</Text>
              <Text style={[Typography.h1, styles.appName]}>ScrollMeter</Text>
            </View>
            <TouchableOpacity onPress={toggleTracking} activeOpacity={0.8} style={styles.toggleBtn}>
              <View style={[styles.statusDot, { backgroundColor: isServiceRunning ? Colors.emerald : Colors.rose }]} />
              <Text style={styles.toggleText}>{isServiceRunning ? 'LIVE ON' : 'PAUSED'}</Text>
            </TouchableOpacity>
          </View>

          {/* Hero Distance */}
          <Animated.View style={[styles.heroCard, { transform: [{ scale: pulseAnim }], opacity: fadeAnim }]}>
            <LinearGradient
              colors={['rgba(99,102,241,0.2)', 'rgba(34,211,238,0.12)']}
              style={styles.heroGradient}
            >
              <Text style={[Typography.label, styles.heroLabel]}>TODAY'S SCROLLED DISTANCE</Text>
              <View style={styles.heroRow}>
                <Text style={[Typography.heroNumber, styles.heroValue]}>{distVal}</Text>
                <Text style={[Typography.h2, styles.heroUnit]}>{distUnit}</Text>
              </View>
              <Text style={[Typography.body, styles.heroSub]}>
                {formatScrollCount(today.scrollCount)} scrolls • ~{metersToSteps(today.distanceMeters).toLocaleString()} finger steps
              </Text>
            </LinearGradient>
          </Animated.View>
        </LinearGradient>

        {/* Interactive Scroll Feed Playground */}
        <View style={styles.section}>
          <View style={styles.playgroundHeader}>
            <Text style={[Typography.h3, styles.sectionTitle]}>Scroll Playground</Text>
            <Text style={[Typography.caption, styles.playgroundSub]}>Swipe feed below to add real distance!</Text>
          </View>

          {/* App selector tabs */}
          <View style={styles.appSelectorRow}>
            {(['instagram', 'youtube', 'tiktok'] as const).map((app) => {
              const meta = APP_META[app];
              const isSelected = activeApp === app;
              return (
                <TouchableOpacity
                  key={app}
                  onPress={() => handleAppSelect(app)}
                  activeOpacity={0.7}
                  style={[styles.appTab, isSelected && styles.appTabSelected]}
                >
                  <Text style={styles.appTabIcon}>{meta.icon}</Text>
                  <Text style={[styles.appTabText, isSelected && styles.appTabTextSelected]}>
                    {meta.name}
                  </Text>
                </TouchableOpacity>
              );
            })}
          </View>

          {/* Scrollable Feed Container */}
          <View style={styles.feedBox}>
            <ScrollView
              nestedScrollEnabled
              showsVerticalScrollIndicator={true}
              onScroll={handlePlaygroundScroll}
              scrollEventThrottle={16}
              style={styles.feedScroll}
            >
              {SAMPLE_POSTS.map((post) => (
                <View key={post.id} style={[styles.feedCard, { borderColor: post.color + '44' }]}>
                  <View style={styles.feedCardHeader}>
                    <Text style={styles.feedCardBadge}>{post.tag}</Text>
                    <Text style={styles.feedCardDot}>•</Text>
                    <Text style={styles.feedCardAction}>Swipe up 👆</Text>
                  </View>
                  <Text style={styles.feedCardTitle}>{post.title}</Text>
                  <View style={[styles.feedCardPlaceholder, { backgroundColor: post.color + '15' }]}>
                    <Text style={{ color: post.color, fontWeight: '600' }}>[ Interactive Feed Card ]</Text>
                  </View>
                </View>
              ))}
            </ScrollView>
          </View>
        </View>

        {/* Quick Stats Grid */}
        <View style={styles.section}>
          <Text style={[Typography.h3, styles.sectionTitle]}>Today's Overview</Text>
          <View style={styles.grid}>
            <StatCard
              title="Lifetime Distance"
              value={lifetimeFmt.value}
              unit={lifetimeFmt.unit}
              icon="🌍"
              style={styles.gridCard}
            />
            <StatCard
              title="Total Scrolls"
              value={formatScrollCount(today.scrollCount)}
              icon="📜"
              style={styles.gridCard}
            />
            <StatCard
              title="Session Time"
              value={formatDuration(today.sessionDuration)}
              icon="⏱️"
              style={styles.gridCard}
            />
            <StatCard
              title="Achievements"
              value={unlocked.length.toString()}
              unit={`/ 10`}
              icon="🏆"
              style={styles.gridCard}
            />
          </View>
        </View>

        {/* App Breakdown */}
        <View style={styles.section}>
          <Text style={[Typography.h3, styles.sectionTitle]}>App Breakdown</Text>
          {(['instagram', 'youtube', 'tiktok'] as const).map((appKey) => {
            const distKey = appKey === 'instagram' ? 'instagramDistance'
              : appKey === 'youtube' ? 'youtubeDistance'
              : 'tiktokDistance';
            const distance = today[distKey];
            const totalToday = today.distanceMeters;
            const pct = totalToday > 0 ? (distance / totalToday) * 100 : 0;
            const meta = APP_META[appKey];
            const fmt = formatDistance(distance);
            return (
              <View key={appKey} style={styles.appRow}>
                <Text style={styles.appIcon}>{meta.icon}</Text>
                <View style={styles.appInfo}>
                  <Text style={[Typography.bodyLarge, styles.appName2]}>{meta.name}</Text>
                  <View style={styles.appBarBg}>
                    <View style={[styles.appBarFill, { width: `${pct}%`, backgroundColor: meta.color }]} />
                  </View>
                </View>
                <Text style={[Typography.body, styles.appDist]}>{fmt.value}{fmt.unit}</Text>
              </View>
            );
          })}
        </View>

        {/* Next Achievement */}
        {next && (
          <View style={styles.section}>
            <Text style={[Typography.h3, styles.sectionTitle]}>Next Achievement</Text>
            <LinearGradient
              colors={['rgba(99,102,241,0.15)', 'rgba(34,211,238,0.08)']}
              style={styles.nextAchCard}
            >
              <Text style={styles.nextAchIcon}>{next.icon}</Text>
              <View style={styles.nextAchInfo}>
                <Text style={[Typography.h4, styles.nextAchTitle]}>{next.title}</Text>
                <Text style={[Typography.caption, styles.nextAchDesc]}>{next.description}</Text>
                <View style={styles.nextProgressBg}>
                  <LinearGradient
                    colors={[Colors.primary, Colors.cyan]}
                    start={{ x: 0, y: 0 }}
                    end={{ x: 1, y: 0 }}
                    style={[
                      styles.nextProgressFill,
                      { width: `${Math.min((lifetime.distanceMeters / next.targetMeters) * 100, 100)}%` },
                    ]}
                  />
                </View>
              </View>
            </LinearGradient>
          </View>
        )}

        <View style={styles.bottomSpacer} />
      </ScrollView>
    </View>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, backgroundColor: Colors.bg },
  scrollContent: { flexGrow: 1 },

  header: { paddingTop: 60, paddingBottom: 24, paddingHorizontal: 20 },
  headerRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', marginBottom: 24 },
  greeting: { color: Colors.textMuted, marginBottom: 4 },
  appName: { color: Colors.textPrimary },
  toggleBtn: {
    flexDirection: 'row',
    alignItems: 'center',
    backgroundColor: 'rgba(255,255,255,0.08)',
    paddingHorizontal: 12,
    paddingVertical: 8,
    borderRadius: 20,
    gap: 8,
  },
  statusDot: { width: 8, height: 8, borderRadius: 4 },
  toggleText: { color: Colors.textPrimary, fontSize: 11, fontWeight: '700' },

  heroCard: { borderRadius: 24, overflow: 'hidden', borderWidth: 1, borderColor: Colors.borderActive },
  heroGradient: { padding: 28, alignItems: 'center' },
  heroLabel: { color: Colors.textMuted, marginBottom: 8, letterSpacing: 1 },
  heroRow: { flexDirection: 'row', alignItems: 'flex-end', gap: 8 },
  heroValue: { color: Colors.textPrimary },
  heroUnit: { color: Colors.primary, paddingBottom: 10, fontWeight: '700' },
  heroSub: { color: Colors.textSecondary, marginTop: 12, textAlign: 'center' },

  section: { paddingHorizontal: 20, marginTop: 28 },
  sectionTitle: { color: Colors.textPrimary, marginBottom: 4 },
  playgroundHeader: { marginBottom: 12 },
  playgroundSub: { color: Colors.cyan, marginTop: 2 },

  appSelectorRow: { flexDirection: 'row', gap: 10, marginBottom: 12 },
  appTab: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 6,
    paddingVertical: 10,
    borderRadius: 12,
    backgroundColor: Colors.bgCard,
    borderWidth: 1,
    borderColor: Colors.border,
  },
  appTabSelected: {
    backgroundColor: 'rgba(99,102,241,0.2)',
    borderColor: Colors.primary,
  },
  appTabIcon: { fontSize: 14 },
  appTabText: { color: Colors.textMuted, fontSize: 12, fontWeight: '600' },
  appTabTextSelected: { color: Colors.textPrimary },

  feedBox: {
    height: 190,
    borderRadius: 16,
    backgroundColor: Colors.bgCard,
    borderWidth: 1,
    borderColor: Colors.borderActive,
    overflow: 'hidden',
  },
  feedScroll: { padding: 12 },
  feedCard: {
    backgroundColor: 'rgba(255,255,255,0.03)',
    borderRadius: 12,
    padding: 12,
    marginBottom: 10,
    borderWidth: 1,
  },
  feedCardHeader: { flexDirection: 'row', alignItems: 'center', gap: 6, marginBottom: 6 },
  feedCardBadge: { color: Colors.cyan, fontSize: 11, fontWeight: '700' },
  feedCardDot: { color: Colors.textMuted },
  feedCardAction: { color: Colors.textMuted, fontSize: 11 },
  feedCardTitle: { color: Colors.textPrimary, fontWeight: '600', fontSize: 13, marginBottom: 8 },
  feedCardPlaceholder: {
    height: 40,
    borderRadius: 8,
    alignItems: 'center',
    justifyContent: 'center',
  },

  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: 12, marginTop: 12 },
  gridCard: { width: (width - 52) / 2 },

  appRow: {
    flexDirection: 'row', alignItems: 'center', gap: 12,
    backgroundColor: Colors.bgCard, borderRadius: 14,
    padding: 14, marginBottom: 10, marginTop: 6,
    borderWidth: 1, borderColor: Colors.border,
  },
  appIcon: { fontSize: 22 },
  appInfo: { flex: 1 },
  appName2: { color: Colors.textPrimary, marginBottom: 6, fontWeight: '600' },
  appBarBg: { height: 4, borderRadius: 2, backgroundColor: 'rgba(255,255,255,0.08)', overflow: 'hidden' },
  appBarFill: { height: '100%', borderRadius: 2 },
  appDist: { color: Colors.textSecondary, fontWeight: '600' },

  nextAchCard: {
    flexDirection: 'row', alignItems: 'center', gap: 16,
    borderRadius: 20, padding: 20, marginTop: 12,
    borderWidth: 1, borderColor: Colors.borderActive,
  },
  nextAchIcon: { fontSize: 36 },
  nextAchInfo: { flex: 1, gap: 4 },
  nextAchTitle: { color: Colors.textPrimary },
  nextAchDesc: { color: Colors.textMuted, marginBottom: 8 },
  nextProgressBg: { height: 4, borderRadius: 2, backgroundColor: 'rgba(255,255,255,0.1)', overflow: 'hidden' },
  nextProgressFill: { height: '100%', borderRadius: 2 },
  bottomSpacer: { height: 100 },
});
