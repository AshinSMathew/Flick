import React from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  RefreshControl,
  StatusBar,
} from 'react-native';
import { LinearGradient } from 'expo-linear-gradient';
import { Colors } from '../assets/colors';

import { Typography } from '../assets/typography';
import { useScrollStats } from '../hooks/useScrollStats';
import ComparisonCard from '../components/ComparisonCard';
import { COMPARISONS, getWalkingEquivalent } from '../utils/comparisons';
import { formatDistanceShort } from '../utils/distanceFormatter';

export default function ComparisonsScreen() {
  const { lifetime, isLoading, refresh } = useScrollStats(15000);
  const totalMeters = lifetime.distanceMeters;
  const walking = getWalkingEquivalent(totalMeters);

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
          <Text style={[Typography.h1, styles.title]}>Comparisons</Text>
          <Text style={[Typography.body, styles.subtitle]}>
            What does {formatDistanceShort(totalMeters)} actually look like?
          </Text>
        </View>

        {/* Walking Equivalent Card */}
        <LinearGradient
          colors={['rgba(16,185,129,0.15)', 'rgba(34,211,238,0.08)']}
          style={styles.walkCard}
        >
          <Text style={[Typography.h3, styles.walkTitle]}>🚶 Walking Equivalent</Text>
          <Text style={[Typography.bodySmall, styles.walkSub]}>
            If you had walked this distance instead...
          </Text>
          <View style={styles.walkGrid}>
            <View style={styles.walkStat}>
              <Text style={[Typography.h2, styles.walkVal]}>{walking.steps.toLocaleString()}</Text>
              <Text style={[Typography.caption, styles.walkLabel]}>STEPS</Text>
            </View>
            <View style={styles.walkStat}>
              <Text style={[Typography.h2, styles.walkVal]}>{walking.calories}</Text>
              <Text style={[Typography.caption, styles.walkLabel]}>CALORIES</Text>
            </View>
            <View style={styles.walkStat}>
              <Text style={[Typography.h2, styles.walkVal]}>{walking.walkingKm}</Text>
              <Text style={[Typography.caption, styles.walkLabel]}>KM</Text>
            </View>
            <View style={styles.walkStat}>
              <Text style={[Typography.h2, styles.walkVal]}>{walking.walkingHours}h</Text>
              <Text style={[Typography.caption, styles.walkLabel]}>HOURS</Text>
            </View>
          </View>
        </LinearGradient>

        {/* Fun Fact */}
        <View style={styles.factCard}>
          <Text style={styles.factEmoji}>💡</Text>
          <Text style={[Typography.bodySmall, styles.factText]}>
            The average person scrolls {formatDistanceShort(130 * 1000)} per year on social media —
            that's the length of a marathon every 5 months!
          </Text>
        </View>

        {/* Landmark Comparisons */}
        <View style={styles.section}>
          <Text style={[Typography.h3, styles.sectionTitle]}>🏛️ Landmark Scale</Text>
          {COMPARISONS.map(c => (
            <ComparisonCard
              key={c.id}
              comparison={c}
              totalMeters={totalMeters}
            />
          ))}
        </View>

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

  walkCard: {
    borderRadius: 24, padding: 20,
    borderWidth: 1, borderColor: 'rgba(16,185,129,0.3)',
    marginBottom: 14,
  },
  walkTitle: { color: Colors.textPrimary, marginBottom: 4 },
  walkSub: { color: Colors.textMuted, marginBottom: 20 },
  walkGrid: { flexDirection: 'row', justifyContent: 'space-between' },
  walkStat: { alignItems: 'center' },
  walkVal: { color: Colors.emerald, fontWeight: '700' },
  walkLabel: { color: Colors.textMuted, marginTop: 2 },

  factCard: {
    flexDirection: 'row', alignItems: 'flex-start', gap: 12,
    backgroundColor: Colors.bgCard, borderRadius: 16,
    padding: 14, marginBottom: 20,
    borderWidth: 1, borderColor: Colors.border,
  },
  factEmoji: { fontSize: 20, marginTop: 1 },
  factText: { color: Colors.textSecondary, flex: 1, lineHeight: 20 },

  section: { marginBottom: 8 },
  sectionTitle: { color: Colors.textPrimary, marginBottom: 14 },
  bottomSpacer: { height: 100 },
});
