import React from 'react';
import { View, Text, StyleSheet } from 'react-native';
import LinearGradient from 'react-native-linear-gradient';
import { Colors } from '../assets/colors';
import { Typography } from '../assets/typography';
import { Comparison, getComparisonPercent } from '../utils/comparisons';
import { formatDistanceShort } from '../utils/distanceFormatter';

interface ComparisonCardProps {
  comparison: Comparison;
  totalMeters: number;
}

const ComparisonCard: React.FC<ComparisonCardProps> = ({ comparison, totalMeters }) => {
  const percent = getComparisonPercent(totalMeters, comparison.heightMeters);
  const surpassed = totalMeters >= comparison.heightMeters;
  const times = surpassed ? (totalMeters / comparison.heightMeters).toFixed(1) : null;

  return (
    <View style={styles.card}>
      <View style={styles.header}>
        <Text style={styles.icon}>{comparison.icon}</Text>
        <View style={styles.headerText}>
          <Text style={[Typography.h4, styles.name]}>{comparison.name}</Text>
          <Text style={[Typography.caption, styles.desc]}>{comparison.description}</Text>
        </View>
        <Text style={[Typography.label, styles.distance]}>
          {formatDistanceShort(comparison.heightMeters)}
        </Text>
      </View>

      {/* Progress */}
      <View style={styles.progressBg}>
        <LinearGradient
          colors={surpassed ? Colors.gradientPrimary : [Colors.primary, Colors.primaryDark]}
          start={{ x: 0, y: 0 }}
          end={{ x: 1, y: 0 }}
          style={[styles.progressFill, { width: `${percent}%` }]}
        />
      </View>

      <View style={styles.footer}>
        {surpassed ? (
          <Text style={[Typography.caption, styles.surpassedText]}>
            ✓ Surpassed {times}×!
          </Text>
        ) : (
          <Text style={[Typography.caption, styles.remainingText]}>
            {formatDistanceShort(comparison.heightMeters - totalMeters)} remaining
          </Text>
        )}
        <Text style={[Typography.caption, styles.percentText]}>{percent.toFixed(0)}%</Text>
      </View>
    </View>
  );
};

const styles = StyleSheet.create({
  card: {
    backgroundColor: Colors.bgCard,
    borderRadius: 16,
    padding: 16,
    marginBottom: 12,
    borderWidth: 1,
    borderColor: Colors.border,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    marginBottom: 12,
    gap: 12,
  },
  icon: {
    fontSize: 28,
  },
  headerText: {
    flex: 1,
  },
  name: {
    color: Colors.textPrimary,
  },
  desc: {
    color: Colors.textMuted,
    marginTop: 2,
  },
  distance: {
    color: Colors.textSecondary,
  },
  progressBg: {
    height: 6,
    borderRadius: 3,
    backgroundColor: 'rgba(255,255,255,0.08)',
    overflow: 'hidden',
    marginBottom: 8,
  },
  progressFill: {
    height: '100%',
    borderRadius: 3,
  },
  footer: {
    flexDirection: 'row',
    justifyContent: 'space-between',
  },
  surpassedText: {
    color: Colors.emerald,
    fontWeight: '600',
  },
  remainingText: {
    color: Colors.textMuted,
  },
  percentText: {
    color: Colors.textSecondary,
  },
});

export default ComparisonCard;
