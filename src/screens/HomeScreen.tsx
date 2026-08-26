import React, { useState, useEffect } from 'react';
import {
  StyleSheet,
  Text,
  View,
  ScrollView,
  TouchableOpacity,
  SafeAreaView,
  StatusBar,
  Alert,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { Colors } from '../assets/colors';
import ScrollService, { TodayStats } from '../services/ScrollNativeModule';
import { ScrollDistanceModal } from '../components/ScrollDistanceModal';
import { PermissionModal } from '../components/PermissionModal';
import { PHONE_PRESETS, getPhysicalScreenDimensions } from '../utils/ScreenSizeCalculator';

export default function HomeScreen() {
  const [todayStats, setTodayStats] = useState<TodayStats | null>(null);
  const [hasPermission, setHasPermission] = useState<boolean>(false);
  const [phoneSize, setPhoneSize] = useState<number>(6.7);
  const [calculatorVisible, setCalculatorVisible] = useState<boolean>(false);
  const [permissionVisible, setPermissionVisible] = useState<boolean>(false);
  const [selectedPlatform, setSelectedPlatform] = useState<'instagram' | 'youtube' | 'tiktok'>('instagram');

  useEffect(() => {
    const unsubscribe = ScrollService.subscribe(({ today, hasPermission, phoneSize }) => {
      setTodayStats(today);
      setHasPermission(hasPermission);
      setPhoneSize(phoneSize);
    });
    return () => unsubscribe();
  }, []);

  const handleAppLaunch = (app: 'instagram' | 'youtube' | 'tiktok') => {
    setSelectedPlatform(app);

    // If permission has not been granted yet, ask for permission first!
    if (!hasPermission) {
      setPermissionVisible(true);
    } else {
      setCalculatorVisible(true);
    }
  };

  const handleGrantPermission = async () => {
    await ScrollService.setPermission(true);
    setPermissionVisible(false);
    setCalculatorVisible(true);
  };

  const handleDenyPermission = () => {
    setPermissionVisible(false);
  };

  const handleSelectSize = (size: number) => {
    setPhoneSize(size);
    ScrollService.setPhoneSize(size);
  };

  const handleResetData = () => {
    Alert.alert(
      'Reset Statistics',
      'Are you sure you want to reset all tracked scroll distance metrics to zero?',
      [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Reset to 0',
          style: 'destructive',
          onPress: async () => {
            await ScrollService.resetStatistics();
          },
        },
      ]
    );
  };

  const formatDuration = (seconds: number = 0) => {
    const mins = Math.floor(seconds / 60);
    const secs = seconds % 60;
    return `${mins}m ${secs}s`;
  };

  const getAppName = (app: 'instagram' | 'youtube' | 'tiktok') => {
    if (app === 'instagram') return 'Instagram Reels';
    if (app === 'youtube') return 'YouTube Shorts';
    return 'TikTok Feed';
  };

  const screenSpecs = getPhysicalScreenDimensions(phoneSize);

  return (
    <SafeAreaView style={styles.safeArea}>
      <StatusBar barStyle="dark-content" backgroundColor={Colors.bg} />
      <ScrollView
        style={styles.container}
        contentContainerStyle={styles.contentContainer}
        showsVerticalScrollIndicator={false}
      >
        {/* 1. Header (56px top padding) */}
        <View style={styles.header}>
          <View style={styles.headerLeft}>
            <Text style={styles.greetingLabel}>SCROLLMETER DASHBOARD</Text>
            <Text style={styles.userName}>Live Tracker</Text>
          </View>

          <TouchableOpacity style={styles.resetCircleButton} onPress={handleResetData}>
            <Ionicons name="refresh" size={20} color={Colors.charcoal} />
          </TouchableOpacity>
        </View>

        {/* 2. Permission Banner Status */}
        <TouchableOpacity
          style={[styles.permissionBanner, hasPermission && styles.permissionBannerActive]}
          onPress={() => setPermissionVisible(true)}
          activeOpacity={0.85}
        >
          <Ionicons
            name={hasPermission ? 'checkmark-circle' : 'shield-outline'}
            size={22}
            color={hasPermission ? Colors.white : Colors.vibrantRed}
          />
          <View style={styles.permissionTextCol}>
            <Text style={[styles.permissionTitle, hasPermission && styles.permissionTitleActive]}>
              {hasPermission ? 'Tracking Permission Granted' : 'Permission Required for Reels/Shorts'}
            </Text>
            <Text style={[styles.permissionSub, hasPermission && styles.permissionSubActive]}>
              {hasPermission ? 'Tap to manage permissions' : 'Tap to enable physical distance tracking'}
            </Text>
          </View>
        </TouchableOpacity>

        {/* 3. Hero Feature Card (Real Distance Starting at 0.0m) */}
        <View style={styles.heroCard}>
          <View style={styles.heroCardHeader}>
            <View style={styles.heroIconHolder}>
              <Ionicons name="speedometer-outline" size={32} color={Colors.vibrantRed} />
            </View>
            <View style={styles.heroTitleCol}>
              <Text style={styles.heroCardTag}>REAL PHYSICAL SCROLL DISTANCE</Text>
              <Text style={styles.heroCardTitle}>
                {todayStats?.distanceMeters.toFixed(2) || '0.00'}{' '}
                <Text style={styles.heroUnit}>meters</Text>
              </Text>
            </View>
          </View>

          {/* 2-Column Bento Grid */}
          <View style={styles.bentoGrid}>
            <View style={styles.bentoCard}>
              <View style={styles.bentoIconBadge}>
                <Ionicons name="swap-vertical-outline" size={16} color={Colors.vibrantRed} />
              </View>
              <View style={styles.bentoTextGroup}>
                <Text style={styles.bentoLabel}>TOTAL SWIPES</Text>
                <Text style={styles.bentoValue}>{todayStats?.scrollCount || 0}</Text>
              </View>
            </View>

            <View style={styles.bentoCard}>
              <View style={styles.bentoIconBadge}>
                <Ionicons name="time-outline" size={16} color={Colors.vibrantRed} />
              </View>
              <View style={styles.bentoTextGroup}>
                <Text style={styles.bentoLabel}>TIME SPENT</Text>
                <Text style={styles.bentoValue}>{formatDuration(todayStats?.sessionDuration)}</Text>
              </View>
            </View>
          </View>

          {/* Info Box */}
          <View style={styles.alertInfoBox}>
            <Ionicons name="hardware-chip-outline" size={18} color={Colors.charcoal} />
            <Text style={styles.alertInfoText}>
              Configured for {phoneSize}" display ({screenSpecs.physicalHeightMm.toFixed(1)} mm height).
            </Text>
          </View>
        </View>

        {/* 4. Display Size Configurator */}
        <Text style={styles.sectionHeader}>MOBILE PHONE DISPLAY CONFIGURATION</Text>
        <View style={styles.presetRow}>
          {PHONE_PRESETS.map((item) => {
            const isActive = phoneSize === item.diagonalInches;
            return (
              <TouchableOpacity
                key={item.id}
                style={[styles.presetChip, isActive && styles.presetChipActive]}
                onPress={() => handleSelectSize(item.diagonalInches)}
              >
                <Text style={[styles.presetText, isActive && styles.presetTextActive]}>
                  {item.diagonalInches}"
                </Text>
              </TouchableOpacity>
            );
          })}
        </View>

        {/* 5. App Launchers with Pop-Up Trigger */}
        <Text style={styles.sectionHeader}>OPEN CALCULATOR POP-UP</Text>

        {/* Item 1: Instagram Reels */}
        <TouchableOpacity
          style={styles.appLauncherCard}
          onPress={() => handleAppLaunch('instagram')}
          activeOpacity={0.85}
        >
          <View style={[styles.appIconBox, { backgroundColor: 'rgba(225, 48, 108, 0.1)' }]}>
            <Ionicons name="logo-instagram" size={28} color={Colors.instagram} />
          </View>

          <View style={styles.appTextCol}>
            <Text style={styles.appTitle}>Instagram Reels</Text>
            <Text style={styles.appSub}>
              {todayStats?.instagramDistance.toFixed(2) || '0.00'}m scrolled ({todayStats?.instagramScrolls || 0} reels)
            </Text>
          </View>

          <View style={styles.launchButton}>
            <Text style={styles.launchButtonText}>OPEN</Text>
            <Ionicons name="open-outline" size={14} color={Colors.white} />
          </View>
        </TouchableOpacity>

        {/* Item 2: YouTube Shorts */}
        <TouchableOpacity
          style={styles.appLauncherCard}
          onPress={() => handleAppLaunch('youtube')}
          activeOpacity={0.85}
        >
          <View style={[styles.appIconBox, { backgroundColor: 'rgba(255, 0, 0, 0.1)' }]}>
            <Ionicons name="logo-youtube" size={28} color={Colors.youtube} />
          </View>

          <View style={styles.appTextCol}>
            <Text style={styles.appTitle}>YouTube Shorts</Text>
            <Text style={styles.appSub}>
              {todayStats?.youtubeDistance.toFixed(2) || '0.00'}m scrolled ({todayStats?.youtubeScrolls || 0} shorts)
            </Text>
          </View>

          <View style={styles.launchButton}>
            <Text style={styles.launchButtonText}>OPEN</Text>
            <Ionicons name="open-outline" size={14} color={Colors.white} />
          </View>
        </TouchableOpacity>

        {/* Item 3: TikTok Feed */}
        <TouchableOpacity
          style={styles.appLauncherCard}
          onPress={() => handleAppLaunch('tiktok')}
          activeOpacity={0.85}
        >
          <View style={[styles.appIconBox, { backgroundColor: 'rgba(0, 242, 254, 0.1)' }]}>
            <Ionicons name="logo-tiktok" size={28} color={Colors.tiktok} />
          </View>

          <View style={styles.appTextCol}>
            <Text style={styles.appTitle}>TikTok Feed</Text>
            <Text style={styles.appSub}>
              {todayStats?.tiktokDistance.toFixed(2) || '0.00'}m scrolled ({todayStats?.tiktokScrolls || 0} videos)
            </Text>
          </View>

          <View style={styles.launchButton}>
            <Text style={styles.launchButtonText}>OPEN</Text>
            <Ionicons name="open-outline" size={14} color={Colors.white} />
          </View>
        </TouchableOpacity>
      </ScrollView>

      {/* Permission Modal Prompt */}
      <PermissionModal
        visible={permissionVisible}
        onGrant={handleGrantPermission}
        onDeny={handleDenyPermission}
        appName={getAppName(selectedPlatform)}
      />

      {/* Distance Calculator Pop-Up Modal */}
      <ScrollDistanceModal
        visible={calculatorVisible}
        onClose={() => setCalculatorVisible(false)}
        platform={selectedPlatform}
      />
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safeArea: {
    flex: 1,
    backgroundColor: Colors.bg,
  },
  container: {
    flex: 1,
    backgroundColor: Colors.bg,
  },
  contentContainer: {
    paddingHorizontal: 20,
    paddingBottom: 40,
  },
  header: {
    paddingTop: 56,
    paddingBottom: 16,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  headerLeft: {},
  greetingLabel: {
    fontSize: 11,
    fontWeight: '800',
    color: Colors.grayGreen,
    letterSpacing: 1.5,
  },
  userName: {
    fontSize: 28,
    fontWeight: '900',
    color: Colors.charcoal,
    marginTop: 2,
  },
  resetCircleButton: {
    width: 44,
    height: 44,
    borderRadius: 22,
    backgroundColor: Colors.white,
    borderWidth: 1,
    borderColor: Colors.cardBorder,
    alignItems: 'center',
    justifyContent: 'center',
  },
  permissionBanner: {
    backgroundColor: Colors.white,
    borderRadius: 24,
    padding: 16,
    borderWidth: 1,
    borderColor: Colors.cardBorder,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    marginBottom: 16,
  },
  permissionBannerActive: {
    backgroundColor: Colors.charcoal,
    borderColor: Colors.charcoal,
  },
  permissionTextCol: {
    flex: 1,
  },
  permissionTitle: {
    fontSize: 14,
    fontWeight: '800',
    color: Colors.charcoal,
  },
  permissionTitleActive: {
    color: Colors.white,
  },
  permissionSub: {
    fontSize: 11,
    fontWeight: '600',
    color: Colors.textSecondary,
    marginTop: 1,
  },
  permissionSubActive: {
    color: Colors.grayGreen,
  },
  heroCard: {
    backgroundColor: Colors.white,
    borderRadius: 40,
    padding: 24,
    marginBottom: 20,
    borderWidth: 1,
    borderColor: Colors.cardBorder,
    shadowColor: '#000',
    shadowOffset: { width: 0, height: 10 },
    shadowOpacity: 0.05,
    shadowRadius: 20,
    elevation: 3,
  },
  heroCardHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 16,
    marginBottom: 20,
  },
  heroIconHolder: {
    width: 60,
    height: 60,
    borderRadius: 20,
    backgroundColor: Colors.white,
    alignItems: 'center',
    justifyContent: 'center',
    borderWidth: 1,
    borderColor: Colors.cardBorder,
  },
  heroTitleCol: {
    flex: 1,
  },
  heroCardTag: {
    fontSize: 10,
    fontWeight: '800',
    color: Colors.grayGreen,
    letterSpacing: 1.2,
  },
  heroCardTitle: {
    fontSize: 32,
    fontWeight: '900',
    color: Colors.charcoal,
    marginTop: 2,
  },
  heroUnit: {
    fontSize: 18,
    fontWeight: '700',
    color: Colors.grayGreen,
  },
  bentoGrid: {
    flexDirection: 'row',
    gap: 12,
    marginBottom: 16,
  },
  bentoCard: {
    flex: 1,
    backgroundColor: 'rgba(255, 255, 255, 0.8)',
    borderRadius: 16,
    padding: 12,
    borderWidth: 1,
    borderColor: Colors.cardBorder,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
  },
  bentoIconBadge: {
    width: 32,
    height: 32,
    borderRadius: 16,
    backgroundColor: 'rgba(202, 0, 19, 0.1)',
    alignItems: 'center',
    justifyContent: 'center',
  },
  bentoTextGroup: {},
  bentoLabel: {
    fontSize: 10,
    fontWeight: '700',
    color: Colors.grayGreen,
    letterSpacing: 0.8,
  },
  bentoValue: {
    fontSize: 14,
    fontWeight: '900',
    color: Colors.charcoal,
    marginTop: 1,
  },
  alertInfoBox: {
    backgroundColor: 'rgba(183, 198, 194, 0.2)',
    borderRadius: 16,
    paddingVertical: 12,
    paddingHorizontal: 16,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
  },
  alertInfoText: {
    fontSize: 12,
    fontWeight: '600',
    color: Colors.charcoal,
    flex: 1,
  },
  sectionHeader: {
    fontSize: 11,
    fontWeight: '800',
    color: Colors.grayGreen,
    letterSpacing: 1.2,
    marginBottom: 10,
    marginTop: 8,
  },
  presetRow: {
    flexDirection: 'row',
    gap: 8,
    marginBottom: 16,
  },
  presetChip: {
    flex: 1,
    paddingVertical: 12,
    borderRadius: 16,
    backgroundColor: Colors.white,
    borderWidth: 1,
    borderColor: Colors.cardBorder,
    alignItems: 'center',
  },
  presetChipActive: {
    backgroundColor: Colors.charcoal,
    borderColor: Colors.charcoal,
  },
  presetText: {
    fontSize: 13,
    fontWeight: '800',
    color: Colors.charcoal,
  },
  presetTextActive: {
    color: Colors.white,
  },
  appLauncherCard: {
    backgroundColor: Colors.white,
    borderRadius: 24,
    padding: 16,
    marginBottom: 12,
    borderWidth: 1,
    borderColor: Colors.cardBorder,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 16,
  },
  appIconBox: {
    width: 56,
    height: 56,
    borderRadius: 20,
    alignItems: 'center',
    justifyContent: 'center',
  },
  appTextCol: {
    flex: 1,
  },
  appTitle: {
    fontSize: 17,
    fontWeight: '800',
    color: Colors.charcoal,
  },
  appSub: {
    fontSize: 12,
    fontWeight: '600',
    color: Colors.textSecondary,
    marginTop: 2,
  },
  launchButton: {
    backgroundColor: Colors.vibrantRed,
    paddingHorizontal: 14,
    paddingVertical: 10,
    borderRadius: 16,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
  },
  launchButtonText: {
    fontSize: 12,
    fontWeight: '900',
    color: Colors.white,
  },
});
