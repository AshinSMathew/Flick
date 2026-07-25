import React, { useEffect, useRef } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  TouchableOpacity,
  Animated,
  RefreshControl,
  StatusBar,
  Dimensions,
} from 'react-native';
import LinearGradient from 'react-native-linear-gradient';
import { Colors } from '../assets/colors';
import { Typography } from '../assets/typography';
import { useScrollStats } from '../hooks/useScrollStats';
import { useAchievements } from '../hooks/useAchievements';
import StatCard from '../components/StatCard';
import PermissionGate from '../components/PermissionGate';
import {
  formatDistance,
  formatScrollCount,
  formatDuration,
  metersToSteps,
} from '../utils/distanceFormatter';
import { getNextAchievement } from '../utils/achievementChecker';

const { width } = Dimensions.get('window');

const APP_ICONS: Record<string, { icon: string; color: string }> = {
  'com.instagram.android': { icon: '📸', color: Colors.instagram },
  'com.google.android.youtube': { icon: '▶️', color: Colors.youtube },
  'com.zhiliaoapp.musically': { icon: '🎵', color: Colors.tiktok },
};

const APP_NAMES: Record<string, string> = {
  'com.instagram.android': 'Instagram',
  'com.google.android.youtube': 'YouTube',
  'com.zhiliaoapp.musically': 'TikTok',
};

export default function HomeScreen() {
  const { today, lifetime, isAccessibilityEnabled, isLoading, refresh } = useScrollStats(4000);
  const { unlocked, next } = useAchievements(lifetime.distanceMeters);

  const pulseAnim = useRef(new Animated.Value(1)).current;
  const fadeAnim = useRef(new Animated.Value(0)).current;

  useEffect(() => {
    Animated.timing(fadeAnim, { toValue: 1, duration: 600, useNativeDriver: true }).start();

    if (isAccessibilityEnabled) {
      Animated.loop(
        Animated.sequence([
          Animated.timing(pulseAnim, { toValue: 1.06, duration: 1200, useNativeDriver: true }),
          Animated.timing(pulseAnim, { toValue: 1, duration: 1200, useNativeDriver: true }),
        ])
      ).start();
    }
  }, [isAccessibilityEnabled]);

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
              <Text style={[Typography.label, styles.greeting]}>Good Evening 👋</Text>
              <Text style={[Typography.h1, styles.appName]}>ScrollMeter</Text>
            </View>
            <View style={[styles.statusDot, { backgroundColor: isAccessibilityEnabled ? Colors.emerald : Colors.rose }]} />
          </View>

          {/* Hero Distance */}
          <Animated.View style={[styles.heroCard, { transform: [{ scale: pulseAnim }], opacity: fadeAnim }]}>
            <LinearGradient
              colors={['rgba(99,102,241,0.15)', 'rgba(34,211,238,0.08)']}
              style={styles.heroGradient}
            >
              <Text style={[Typography.label, styles.heroLabel]}>TODAY'S DISTANCE</Text>
              <View style={styles.heroRow}>
                <Text style={[Typography.heroNumber, styles.heroValue]}>{distVal}</Text>
                <Text style={[Typography.h2, styles.heroUnit]}>{distUnit}</Text>
              </View>
              <Text style={[Typography.body, styles.heroSub]}>
                {formatScrollCount(today.scrollCount)} scrolls • {metersToSteps(today.distanceMeters).toLocaleString()} steps equivalent
              </Text>
            </LinearGradient>
          </Animated.View>
        </LinearGradient>

        {/* Permission Gate */}
        {!isAccessibilityEnabled && (
          <PermissionGate isEnabled={false} onRefresh={refresh} />
        )}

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
          <Text style={[Typography.h3, styles.sectionTitle]}>By App</Text>
          {(['com.instagram.android', 'com.google.android.youtube', 'com.zhiliaoapp.musically'] as const).map(pkg => {
            const distKey = pkg === 'com.instagram.android' ? 'instagramDistance'
              : pkg === 'com.google.android.youtube' ? 'youtubeDistance'
              : 'tiktokDistance';
            const distance = today[distKey];
            const totalToday = today.distanceMeters;
            const pct = totalToday > 0 ? (distance / totalToday) * 100 : 0;
            const meta = APP_ICONS[pkg];
            const fmt = formatDistance(distance);
            return (
              <View key={pkg} style={styles.appRow}>
                <Text style={styles.appIcon}>{meta.icon}</Text>
                <View style={styles.appInfo}>
                  <Text style={[Typography.bodyLarge, styles.appName2]}>{APP_NAMES[pkg]}</Text>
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
              colors={['rgba(99,102,241,0.1)', 'rgba(34,211,238,0.05)']}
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

        <View style={{ height: 100 }} />
      </ScrollView>
    </View>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, backgroundColor: Colors.bg },
  scrollContent: { flexGrow: 1 },

  header: { paddingTop: 60, paddingBottom: 24, paddingHorizontal: 20 },
  headerRow: { flexDirection: 'row', alignItems: 'flex-start', justifyContent: 'space-between', marginBottom: 24 },
  greeting: { color: Colors.textMuted, marginBottom: 4 },
  appName: { color: Colors.textPrimary },
  statusDot: { width: 10, height: 10, borderRadius: 5, marginTop: 8 },

  heroCard: { borderRadius: 24, overflow: 'hidden', borderWidth: 1, borderColor: Colors.borderActive },
  heroGradient: { padding: 28, alignItems: 'center' },
  heroLabel: { color: Colors.textMuted, marginBottom: 8 },
  heroRow: { flexDirection: 'row', alignItems: 'flex-end', gap: 8 },
  heroValue: { color: Colors.textPrimary },
  heroUnit: { color: Colors.primary, paddingBottom: 10, fontWeight: '700' },
  heroSub: { color: Colors.textSecondary, marginTop: 12, textAlign: 'center' },

  section: { paddingHorizontal: 20, marginTop: 28 },
  sectionTitle: { color: Colors.textPrimary, marginBottom: 16 },

  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: 12 },
  gridCard: { width: (width - 52) / 2 },

  appRow: {
    flexDirection: 'row', alignItems: 'center', gap: 12,
    backgroundColor: Colors.bgCard, borderRadius: 14,
    padding: 14, marginBottom: 10,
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
    borderRadius: 20, padding: 20,
    borderWidth: 1, borderColor: Colors.borderActive,
  },
  nextAchIcon: { fontSize: 36 },
  nextAchInfo: { flex: 1, gap: 4 },
  nextAchTitle: { color: Colors.textPrimary },
  nextAchDesc: { color: Colors.textMuted, marginBottom: 8 },
  nextProgressBg: { height: 4, borderRadius: 2, backgroundColor: 'rgba(255,255,255,0.1)', overflow: 'hidden' },
  nextProgressFill: { height: '100%', borderRadius: 2 },
});
