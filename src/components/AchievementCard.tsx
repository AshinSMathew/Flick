import React from 'react';
import { View, Text, StyleSheet, TouchableOpacity } from 'react-native';
import { LinearGradient } from 'expo-linear-gradient';
import * as Haptics from 'expo-haptics';
import { Colors } from '../assets/colors';
import { Achievement } from '../utils/achievementChecker';
import { formatDistanceShort } from '../utils/distanceFormatter';

interface AchievementCardProps {
  achievement: Achievement;
  totalMeters: number;
  isUnlocked: boolean;
  onPress?: () => void;
}

const AchievementCard: React.FC<AchievementCardProps> = ({
  achievement,
  totalMeters,
  isUnlocked,
  onPress,
}) => {
  const progress = Math.min((totalMeters / achievement.targetMeters) * 100, 100);
  const remaining = Math.max(achievement.targetMeters - totalMeters, 0);

  const handlePress = () => {
    Haptics.selectionAsync();
    if (onPress) onPress();
  };

  const bgColors: [string, string, ...string[]] = isUnlocked
    ? [achievement.color[0] || Colors.vibrantRed, achievement.color[1] || Colors.charcoal]
    : [Colors.bgCard, Colors.bgCardHover];

  const fillColors: [string, string, ...string[]] = isUnlocked
    ? [achievement.color[0] || Colors.vibrantRed, achievement.color[1] || Colors.charcoal]
    : [Colors.primary, Colors.cyan];

  return (
    <TouchableOpacity onPress={handlePress} activeOpacity={0.85} style={styles.wrapper}>
      <LinearGradient
        colors={bgColors}
        start={{ x: 0, y: 0 }}
        end={{ x: 1, y: 1 }}
        style={[styles.card, !isUnlocked && styles.locked]}
      >
        <View style={[styles.iconWrap, isUnlocked && styles.iconWrapUnlocked]}>
          <Text style={styles.icon}>{achievement.icon}</Text>
        </View>

        <View style={styles.info}>
          <Text style={[styles.title, isUnlocked && styles.titleUnlocked]}>
            {achievement.title}
          </Text>
          <Text style={styles.desc}>{achievement.description}</Text>

          <View style={styles.progressBg}>
            <LinearGradient
              colors={fillColors}
              start={{ x: 0, y: 0 }}
              end={{ x: 1, y: 0 }}
              style={[styles.progressFill, { width: `${progress}%` }]}
            />
          </View>

          <View style={styles.progressRow}>
            <Text style={styles.progressText}>
              {isUnlocked ? '✓ Unlocked!' : `${formatDistanceShort(remaining)} to go`}
            </Text>
            <Text style={styles.progressText}>
              {progress.toFixed(0)}%
            </Text>
          </View>
        </View>
      </LinearGradient>
    </TouchableOpacity>
  );
};

const styles = StyleSheet.create({
  wrapper: {
    marginBottom: 12,
  },
  card: {
    borderRadius: 20,
    padding: 16,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 16,
    borderWidth: 1,
    borderColor: Colors.border,
  },
  locked: {
    opacity: 0.75,
  },
  iconWrap: {
    width: 52,
    height: 52,
    borderRadius: 16,
    backgroundColor: 'rgba(255,255,255,0.1)',
    alignItems: 'center',
    justifyContent: 'center',
  },
  iconWrapUnlocked: {
    backgroundColor: 'rgba(255,255,255,0.2)',
  },
  icon: {
    fontSize: 26,
  },
  info: {
    flex: 1,
    gap: 4,
  },
  title: {
    fontSize: 16,
    fontWeight: '800',
    color: Colors.textSecondary,
  },
  titleUnlocked: {
    color: Colors.textPrimary,
  },
  desc: {
    fontSize: 12,
    color: Colors.textMuted,
    marginBottom: 8,
  },
  progressBg: {
    height: 4,
    borderRadius: 2,
    backgroundColor: 'rgba(255,255,255,0.1)',
    overflow: 'hidden',
  },
  progressFill: {
    height: '100%',
    borderRadius: 2,
  },
  progressRow: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    marginTop: 4,
  },
  progressText: {
    fontSize: 11,
    color: Colors.textMuted,
  },
});

export default AchievementCard;
