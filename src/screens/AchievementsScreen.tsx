import React, { useEffect, useRef } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  Animated,
  RefreshControl,
  StatusBar,
} from 'react-native';
import { LinearGradient } from 'expo-linear-gradient';
import { Colors } from '../assets/colors';
import { Typography } from '../assets/typography';

import { useScrollStats } from '../hooks/useScrollStats';
import { useAchievements } from '../hooks/useAchievements';
import AchievementCard from '../components/AchievementCard';
import { formatDistanceShort } from '../utils/distanceFormatter';
import { ACHIEVEMENTS } from '../utils/achievementChecker';

export default function AchievementsScreen() {
  const { lifetime, isLoading, refresh } = useScrollStats(15000);
  const { unlocked, locked, next, progressPercent, newlyUnlocked, clearNewlyUnlocked } =
    useAchievements(lifetime.distanceMeters);

  const glowAnim = useRef(new Animated.Value(0)).current;

  useEffect(() => {
    if (newlyUnlocked.length > 0) {
      Animated.loop(
        Animated.sequence([
          Animated.timing(glowAnim, { toValue: 1, duration: 700, useNativeDriver: true }),
          Animated.timing(glowAnim, { toValue: 0, duration: 700, useNativeDriver: true }),
        ]),
        { iterations: 5 }
      ).start(() => clearNewlyUnlocked());
    }
  }, [newlyUnlocked.length, clearNewlyUnlocked, glowAnim]);

  return (
    <View style={styles.root}>
      <StatusBar barStyle="light-content" backgroundColor={Colors.bg} />
      <ScrollView
        showsVerticalScrollIndicator={false}
        refreshControl={<RefreshControl refreshing={isLoading} onRefresh={refresh} tintColor={Colors.primary} />}
        contentContainerStyle={styles.content}
      >
        {/* Header */}
        <View style={styles.header}>
          <Text style={[Typography.h1, styles.title]}>Achievements</Text>
          <Text style={[Typography.body, styles.subtitle]}>
            {unlocked.length} of {ACHIEVEMENTS.length} unlocked
          </Text>
        </View>

        {/* Progress Summary */}
        <LinearGradient
          colors={['rgba(99,102,241,0.15)', 'rgba(34,211,238,0.08)']}
          style={styles.summaryCard}
        >
          <View style={styles.summaryRow}>
            <View style={styles.summaryItem}>
              <Text style={[Typography.heroNumber, styles.bigNum]}>{unlocked.length}</Text>
              <Text style={[Typography.label, styles.summaryLabel]}>UNLOCKED</Text>
            </View>
            <View style={styles.divider} />
            <View style={styles.summaryItem}>
              <Text style={[Typography.heroNumber, styles.bigNum]}>{locked.length}</Text>
              <Text style={[Typography.label, styles.summaryLabel]}>REMAINING</Text>
            </View>
          </View>

          {/* Total distance */}
          <View style={styles.distRow}>
            <Text style={[Typography.body, styles.distLabel]}>Lifetime distance: </Text>
            <Text style={[Typography.body, styles.distValue]}>
              {formatDistanceShort(lifetime.distanceMeters)}
            </Text>
          </View>

          {/* Progress to next */}
          {next && (
            <>
              <View style={styles.nextRow}>
                <Text style={[Typography.caption, styles.nextLabel]}>
                  Next: {next.icon} {next.title}
                </Text>
                <Text style={[Typography.caption, styles.nextPct]}>
                  {progressPercent.toFixed(0)}%
                </Text>
              </View>
              <View style={styles.progressBg}>
                <LinearGradient
                  colors={[Colors.primary, Colors.cyan]}
                  start={{ x: 0, y: 0 }}
                  end={{ x: 1, y: 0 }}
                  style={[styles.progressFill, { width: `${progressPercent}%` }]}
                />
              </View>
            </>
          )}
        </LinearGradient>

        {/* Newly Unlocked Banner */}
        {newlyUnlocked.length > 0 && (
          <Animated.View style={[styles.newBanner, { opacity: glowAnim.interpolate({ inputRange: [0, 1], outputRange: [0.7, 1] }) }]}>
            <LinearGradient
              colors={Colors.gradientAchievement}
              start={{ x: 0, y: 0 }}
              end={{ x: 1, y: 0 }}
              style={styles.newBannerGradient}
            >
              <Text style={styles.newBannerIcon}>{newlyUnlocked[0].icon}</Text>
              <View>
                <Text style={[Typography.label, styles.whiteText]}>NEW ACHIEVEMENT!</Text>
                <Text style={[Typography.h4, styles.whiteText]}>{newlyUnlocked[0].title}</Text>
              </View>
            </LinearGradient>
          </Animated.View>
        )}

        {/* Unlocked Achievements */}
        {unlocked.length > 0 && (
          <View style={styles.section}>
            <Text style={[Typography.h3, styles.sectionTitle]}>🏆 Unlocked</Text>
            {unlocked.map(a => (
              <AchievementCard
                key={a.id}
                achievement={a}
                totalMeters={lifetime.distanceMeters}
                isUnlocked={true}
              />
            ))}
          </View>
        )}

        {/* Locked Achievements */}
        {locked.length > 0 && (
          <View style={styles.section}>
            <Text style={[Typography.h3, styles.sectionTitle]}>🔒 Locked</Text>
            {locked.map(a => (
              <AchievementCard
                key={a.id}
                achievement={a}
                totalMeters={lifetime.distanceMeters}
                isUnlocked={false}
              />
            ))}
          </View>
        )}

        <View style={styles.bottomSpacer} />
      </ScrollView>
    </View>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, backgroundColor: Colors.bg },
  content: { paddingHorizontal: 20 },
  header: { paddingTop: 60, marginBottom: 20 },
  title: { color: Colors.textPrimary },
  subtitle: { color: Colors.textSecondary, marginTop: 4 },

  summaryCard: {
    borderRadius: 24, padding: 24,
    borderWidth: 1, borderColor: Colors.borderActive,
    marginBottom: 20,
  },
  summaryRow: { flexDirection: 'row', justifyContent: 'center', gap: 40, marginBottom: 16 },
  summaryItem: { alignItems: 'center' },
  bigNum: { color: Colors.textPrimary, fontSize: 52, lineHeight: 60 },
  summaryLabel: { color: Colors.textMuted },
  divider: { width: 1, backgroundColor: Colors.border },
  distRow: { flexDirection: 'row', justifyContent: 'center', marginBottom: 12 },
  distLabel: { color: Colors.textMuted },
  distValue: { color: Colors.primary, fontWeight: '700' },
  nextRow: { flexDirection: 'row', justifyContent: 'space-between', marginBottom: 6 },
  nextLabel: { color: Colors.textSecondary },
  nextPct: { color: Colors.primary },
  progressBg: { height: 6, borderRadius: 3, backgroundColor: 'rgba(255,255,255,0.1)', overflow: 'hidden' },
  progressFill: { height: '100%', borderRadius: 3 },

  newBanner: { marginBottom: 16, borderRadius: 16, overflow: 'hidden' },
  newBannerGradient: { flexDirection: 'row', alignItems: 'center', padding: 16, gap: 14 },
  newBannerIcon: { fontSize: 32 },
  whiteText: { color: '#ffffff' },

  section: { marginBottom: 12 },
  sectionTitle: { color: Colors.textPrimary, marginBottom: 14 },
  bottomSpacer: { height: 100 },
});
