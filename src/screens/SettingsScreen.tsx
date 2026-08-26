import React, { useState } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  TouchableOpacity,
  Switch,
  Alert,
  StatusBar,
} from 'react-native';
import { LinearGradient } from 'expo-linear-gradient';
import * as Haptics from 'expo-haptics';
import { Colors } from '../assets/colors';
import { Typography } from '../assets/typography';
import { useScrollStats } from '../hooks/useScrollStats';
import ScrollService from '../services/ScrollTrackingService';
import { formatDistanceShort, formatDuration } from '../utils/distanceFormatter';

interface SettingRowProps {
  icon: string;
  title: string;
  subtitle?: string;
  onPress?: () => void;
  right?: React.ReactNode;
  danger?: boolean;
}

const SettingRow: React.FC<SettingRowProps> = ({ icon, title, subtitle, onPress, right, danger }) => (
  <TouchableOpacity
    onPress={onPress}
    disabled={!onPress}
    activeOpacity={onPress ? 0.7 : 1}
    style={styles.settingRow}
  >
    <View style={styles.settingIcon}>
      <Text style={styles.settingIconText}>{icon}</Text>
    </View>
    <View style={styles.settingInfo}>
      <Text style={[Typography.bodyLarge, styles.settingTitle, danger && styles.dangerText]}>
        {title}
      </Text>
      {subtitle && (
        <Text style={[Typography.caption, styles.settingSubtitle]}>{subtitle}</Text>
      )}
    </View>
    {right ?? (onPress && !subtitle ? (
      <Text style={styles.chevron}>›</Text>
    ) : null)}
  </TouchableOpacity>
);

export default function SettingsScreen() {
  const { today, lifetime, isServiceRunning, refresh } = useScrollStats();
  const [isResetting, setIsResetting] = useState(false);

  const handleToggleTracking = async (val: boolean) => {
    Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Light);
    if (val) {
      await ScrollService.startTracking();
    } else {
      await ScrollService.stopTracking();
    }
    refresh();
  };

  const handleGenerateSample = async () => {
    Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success);
    await ScrollService.generateSampleData();
    Alert.alert('Demo Data Generated! 🎉', 'Sample distance and history have been added. Check your Home, Statistics, and Achievements tabs.');
    refresh();
  };

  const handleReset = () => {
    Haptics.notificationAsync(Haptics.NotificationFeedbackType.Warning);
    Alert.alert(
      'Reset All Data',
      'This will permanently delete all your scroll history, statistics, and achievements progress. This cannot be undone.',
      [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Reset Everything',
          style: 'destructive',
          onPress: async () => {
            setIsResetting(true);
            await ScrollService.resetStatistics();
            setIsResetting(false);
            Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success);
            Alert.alert('Done', 'All data has been reset.');
            refresh();
          },
        },
      ]
    );
  };

  return (
    <View style={styles.root}>
      <StatusBar barStyle="light-content" backgroundColor={Colors.bg} />
      <ScrollView showsVerticalScrollIndicator={false} contentContainerStyle={styles.content}>

        {/* Header */}
        <View style={styles.header}>
          <Text style={[Typography.h1, styles.title]}>Settings</Text>
        </View>

        {/* Profile Summary */}
        <LinearGradient
          colors={['rgba(99,102,241,0.15)', 'rgba(34,211,238,0.08)']}
          style={styles.profileCard}
        >
          <Text style={styles.profileIcon}>📱</Text>
          <View style={{ flex: 1 }}>
            <Text style={[Typography.h3, styles.profileName]}>ScrollMeter Expo</Text>
            <Text style={[Typography.body, styles.profileSub]}>
              Lifetime: {formatDistanceShort(lifetime.distanceMeters)} •{' '}
              {formatDuration(lifetime.sessionDuration)} tracked
            </Text>
          </View>
        </LinearGradient>

        {/* Tracking Section */}
        <View style={styles.sectionLabel}>
          <Text style={[Typography.label, styles.sectionLabelText]}>TRACKING ENGINE</Text>
        </View>
        <View style={styles.card}>
          <SettingRow
            icon="🚀"
            title="Expo Mobile Engine"
            subtitle="Runs 100% in Expo Go with live gesture & session simulation"
            right={
              <View style={styles.activeChip}>
                <Text style={styles.activeChipText}>ACTIVE</Text>
              </View>
            }
          />
          <View style={styles.separator} />
          <SettingRow
            icon="⚡"
            title="Real-Time Scroll Engine"
            subtitle={isServiceRunning ? 'Background & gesture tracking is ON' : 'Paused'}
            right={
              <Switch
                value={isServiceRunning}
                onValueChange={handleToggleToggle => handleToggleTracking(handleToggleToggle)}
                trackColor={{ false: Colors.bgCardHover, true: Colors.primary }}
                thumbColor={isServiceRunning ? Colors.cyan : Colors.textMuted}
              />
            }
          />
        </View>

        {/* Test & Demo Controls */}
        <View style={styles.sectionLabel}>
          <Text style={[Typography.label, styles.sectionLabelText]}>DEMO & TESTING</Text>
        </View>
        <View style={styles.card}>
          <SettingRow
            icon="✨"
            title="Load Sample Demo Data"
            subtitle="Populate charts and achievements with realistic sample history"
            onPress={handleGenerateSample}
          />
        </View>

        {/* Tracked Apps Section */}
        <View style={styles.sectionLabel}>
          <Text style={[Typography.label, styles.sectionLabelText]}>TRACKED PLATFORMS</Text>
        </View>
        <View style={styles.card}>
          {[
            { icon: '📸', name: 'Instagram', dist: today.instagramDistance },
            { icon: '▶️', name: 'YouTube Shorts', dist: today.youtubeDistance },
            { icon: '🎵', name: 'TikTok', dist: today.tiktokDistance },
          ].map((app, i) => (
            <React.Fragment key={app.name}>
              <SettingRow
                icon={app.icon}
                title={app.name}
                subtitle={`Today: ${formatDistanceShort(app.dist)}`}
                right={
                  <View style={styles.activeChip}>
                    <Text style={styles.activeChipText}>ON</Text>
                  </View>
                }
              />
              {i < 2 && <View style={styles.separator} />}
            </React.Fragment>
          ))}
        </View>

        {/* About Section */}
        <View style={styles.sectionLabel}>
          <Text style={[Typography.label, styles.sectionLabelText]}>ABOUT</Text>
        </View>
        <View style={styles.card}>
          <SettingRow
            icon="🔒"
            title="Privacy & Storage"
            subtitle="All data stays 100% on your local device (AsyncStorage)"
          />
          <View style={styles.separator} />
          <SettingRow
            icon="ℹ️"
            title="Version"
            subtitle="ScrollMeter Expo v1.0.0 (Pure React Native)"
          />
        </View>

        {/* Danger Zone */}
        <View style={styles.sectionLabel}>
          <Text style={[Typography.label, styles.dangerLabel]}>DANGER ZONE</Text>
        </View>
        <View style={styles.card}>
          <SettingRow
            icon="🗑️"
            title={isResetting ? 'Resetting…' : 'Reset All Data'}
            subtitle="Permanently delete all statistics"
            onPress={!isResetting ? handleReset : undefined}
            danger
          />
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

  profileCard: {
    flexDirection: 'row', alignItems: 'center', gap: 16,
    borderRadius: 20, padding: 20,
    borderWidth: 1, borderColor: Colors.borderActive,
    marginBottom: 24,
  },
  profileIcon: { fontSize: 40 },
  profileName: { color: Colors.textPrimary },
  profileSub: { color: Colors.textSecondary, marginTop: 4 },

  sectionLabel: { marginBottom: 8, marginTop: 8 },
  sectionLabelText: { color: Colors.textMuted },
  dangerLabel: { color: Colors.rose },

  card: {
    backgroundColor: Colors.bgCard, borderRadius: 16,
    borderWidth: 1, borderColor: Colors.border,
    marginBottom: 8, overflow: 'hidden',
  },
  separator: { height: 1, backgroundColor: Colors.border, marginHorizontal: 16 },

  settingRow: {
    flexDirection: 'row', alignItems: 'center', gap: 14,
    padding: 14, paddingHorizontal: 16,
  },
  settingIcon: {
    width: 36, height: 36, borderRadius: 10,
    backgroundColor: 'rgba(255,255,255,0.05)',
    alignItems: 'center', justifyContent: 'center',
  },
  settingIconText: { fontSize: 18 },
  settingInfo: { flex: 1 },
  settingTitle: { color: Colors.textPrimary },
  dangerText: { color: Colors.rose },
  settingSubtitle: { color: Colors.textMuted, marginTop: 2 },
  chevron: { color: Colors.textMuted, fontSize: 22 },

  activeChip: {
    paddingHorizontal: 10, paddingVertical: 4,
    backgroundColor: Colors.primaryGlow,
    borderRadius: 8, borderWidth: 1, borderColor: Colors.borderActive,
  },
  activeChipText: { color: Colors.primaryLight, fontSize: 11, fontWeight: '700' },
  bottomSpacer: { height: 100 },
});
