import React from 'react';
import { View, Text, StyleSheet, TouchableOpacity } from 'react-native';
import { LinearGradient } from 'expo-linear-gradient';
import * as Haptics from 'expo-haptics';
import { Colors } from '../assets/colors';
import { Typography } from '../assets/typography';

interface PermissionGateProps {
  isEnabled: boolean;
  onRefresh: () => void;
}

const PermissionGate: React.FC<PermissionGateProps> = ({ isEnabled, onRefresh }) => {
  if (isEnabled) return null;

  const handleAction = () => {
    Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Medium);
    onRefresh();
  };

  return (
    <View style={styles.container}>
      <LinearGradient
        colors={[Colors.bgCard, Colors.bgCardHover]}
        style={styles.card}
      >
        <Text style={styles.icon}>🚀</Text>
        <Text style={[Typography.h2, styles.title]}>Expo Tracking Active</Text>
        <Text style={[Typography.body, styles.body]}>
          ScrollMeter is running in Expo Mobile Mode! Track your scroll distance via the interactive Feed Playground and real-time session engine.
        </Text>
        <Text style={[Typography.bodySmall, styles.privacy]}>
          ⚡ 100% Mobile Ready: Instant preview via Expo Go on your phone. No USB connection required!
        </Text>
        <TouchableOpacity onPress={handleAction} activeOpacity={0.8} style={styles.btnWrapper}>
          <LinearGradient
            colors={[Colors.primary, Colors.cyan]}
            start={{ x: 0, y: 0 }}
            end={{ x: 1, y: 0 }}
            style={styles.btn}
          >
            <Text style={[Typography.bodyLarge, styles.btnText]}>Start Live Tracking →</Text>
          </LinearGradient>
        </TouchableOpacity>
      </LinearGradient>
    </View>
  );
};

const styles = StyleSheet.create({
  container: {
    paddingHorizontal: 20,
    paddingTop: 12,
  },
  card: {
    borderRadius: 24,
    padding: 24,
    alignItems: 'center',
    borderWidth: 1,
    borderColor: Colors.borderActive,
  },
  icon: {
    fontSize: 48,
    marginBottom: 12,
  },
  title: {
    color: Colors.textPrimary,
    textAlign: 'center',
    marginBottom: 12,
  },
  body: {
    color: Colors.textSecondary,
    textAlign: 'center',
    lineHeight: 22,
    marginBottom: 16,
  },
  privacy: {
    color: Colors.textMuted,
    textAlign: 'center',
    marginBottom: 24,
  },
  btnWrapper: {
    width: '100%',
    borderRadius: 14,
    overflow: 'hidden',
  },
  btn: {
    paddingVertical: 16,
    alignItems: 'center',
    borderRadius: 14,
  },
  btnText: {
    color: '#FFFFFF',
    fontWeight: '700',
  },
});

export default PermissionGate;

