import React from 'react';
import { View, Text, StyleSheet, TouchableOpacity } from 'react-native';
import LinearGradient from 'react-native-linear-gradient';
import { Colors } from '../assets/colors';
import { Typography } from '../assets/typography';

interface StatCardProps {
  title: string;
  value: string;
  unit?: string;
  subtitle?: string;
  icon?: string;
  gradient?: readonly [string, string, ...string[]];
  onPress?: () => void;
  style?: object;
}

const StatCard: React.FC<StatCardProps> = ({
  title,
  value,
  unit,
  subtitle,
  icon,
  gradient,
  onPress,
  style,
}) => {
  const content = (
    <LinearGradient
      colors={gradient ?? [Colors.bgCard, Colors.bgCardHover]}
      start={{ x: 0, y: 0 }}
      end={{ x: 1, y: 1 }}
      style={[styles.card, style]}
    >
      <View style={styles.header}>
        {icon && <Text style={styles.icon}>{icon}</Text>}
        <Text style={[Typography.label, styles.title]}>{title}</Text>
      </View>
      <View style={styles.valueRow}>
        <Text style={[Typography.display, styles.value]}>{value}</Text>
        {unit && <Text style={[Typography.bodySmall, styles.unit]}>{unit}</Text>}
      </View>
      {subtitle && (
        <Text style={[Typography.caption, styles.subtitle]}>{subtitle}</Text>
      )}
    </LinearGradient>
  );

  if (onPress) {
    return (
      <TouchableOpacity onPress={onPress} activeOpacity={0.8}>
        {content}
      </TouchableOpacity>
    );
  }
  return content;
};

const styles = StyleSheet.create({
  card: {
    borderRadius: 20,
    padding: 20,
    borderWidth: 1,
    borderColor: Colors.border,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    marginBottom: 8,
    gap: 8,
  },
  icon: {
    fontSize: 18,
  },
  title: {
    color: Colors.textSecondary,
    flex: 1,
  },
  valueRow: {
    flexDirection: 'row',
    alignItems: 'flex-end',
    gap: 4,
  },
  value: {
    color: Colors.textPrimary,
  },
  unit: {
    color: Colors.textSecondary,
    paddingBottom: 6,
  },
  subtitle: {
    color: Colors.textMuted,
    marginTop: 6,
  },
});

export default StatCard;
