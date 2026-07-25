import React from 'react';
import { View, Text, StyleSheet, TouchableOpacity } from 'react-native';
import LinearGradient from 'react-native-linear-gradient';
import { Colors } from '../assets/colors';
import { Typography } from '../assets/typography';
import ScrollService from '../services/ScrollNativeModule';

interface PermissionGateProps {
  isEnabled: boolean;
  onRefresh: () => void;
}

const PermissionGate: React.FC<PermissionGateProps> = ({ isEnabled, onRefresh }) => {
  if (isEnabled) return null;

  const handleEnable = async () => {
    await ScrollService.openAccessibilitySettings();
    // Delay refresh to allow user to navigate back
    setTimeout(onRefresh, 2000);
  };

  return (
    <View style={styles.container}>
      <LinearGradient
        colors={[Colors.bgCard, Colors.bgCardHover]}
        style={styles.card}
      >
        <Text style={styles.icon}>⚡</Text>
        <Text style={[Typography.h2, styles.title]}>Enable Tracking</Text>
        <Text style={[Typography.body, styles.body]}>
          ScrollMeter needs Accessibility Service permission to measure your scroll distance on
          Instagram, YouTube Shorts, and TikTok.
        </Text>
        <Text style={[Typography.bodySmall, styles.privacy]}>
          🔒 Privacy-first: No personal content is read or stored. Only scroll events are counted.
        </Text>
        <TouchableOpacity onPress={handleEnable} activeOpacity={0.8} style={styles.btnWrapper}>
          <LinearGradient
            colors={[Colors.primary, Colors.cyan]}
            start={{ x: 0, y: 0 }}
            end={{ x: 1, y: 0 }}
            style={styles.btn}
          >
            <Text style={[Typography.bodyLarge, styles.btnText]}>Enable in Settings →</Text>
          </LinearGradient>
        </TouchableOpacity>
        <TouchableOpacity onPress={onRefresh} style={styles.refreshBtn}>
          <Text style={[Typography.bodySmall, styles.refreshText]}>I've already enabled it</Text>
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
  refreshBtn: {
    marginTop: 16,
    paddingVertical: 8,
  },
  refreshText: {
    color: Colors.textMuted,
  },
});

export default PermissionGate;
