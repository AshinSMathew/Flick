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
  PanResponder,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { Colors } from '../assets/colors';
import ScrollService, { TodayStats } from '../services/ScrollNativeModule';
import { FloatingScoreWidget } from '../components/FloatingScoreWidget';
import { PHONE_PRESETS, getPhysicalScreenDimensions } from '../utils/ScreenSizeCalculator';

export default function HomeScreen() {
  const [todayStats, setTodayStats] = useState<TodayStats | null>(null);
  const [phoneSize, setPhoneSize] = useState<number>(6.7);
  const [selectedApp, setSelectedApp] = useState<'instagram' | 'youtube' | 'tiktok'>('instagram');
  const [showFloatingWidget, setShowFloatingWidget] = useState<boolean>(true);
  const [lastSwipeDelta, setLastSwipeDelta] = useState<number>(0);

  useEffect(() => {
    const unsubscribe = ScrollService.subscribe(({ today, phoneSize }) => {
      setTodayStats(today);
      setPhoneSize(phoneSize);
    });
    return () => unsubscribe();
  }, []);

  // Interactive Reel Swipe gesture handler
  const reelPanResponder = PanResponder.create({
    onStartShouldSetPanResponder: () => true,
    onMoveShouldSetPanResponder: () => true,
    onPanResponderMove: (evt, gestureState) => {
      const deltaY = Math.abs(gestureState.dy);
      if (deltaY > 5) {
        const addedMeters = ScrollService.recordScrollGesture(deltaY, selectedApp);
        setLastSwipeDelta(Number(addedMeters.toFixed(3)));
      }
    },
  });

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
            setLastSwipeDelta(0);
          },
        },
      ]
    );
  };

  const screenSpecs = getPhysicalScreenDimensions(phoneSize);

  const getAppTitle = () => {
    if (selectedApp === 'instagram') return 'Instagram Reels';
    if (selectedApp === 'youtube') return 'YouTube Shorts';
    return 'TikTok Feed';
  };

  return (
    <SafeAreaView style={styles.safeArea}>
      <StatusBar barStyle="dark-content" backgroundColor={Colors.bg} />

      {/* Google Pinned Score Style Draggable Floating Widget */}
      <FloatingScoreWidget
        distanceMeters={todayStats?.distanceMeters || 0}
        swipeCount={todayStats?.scrollCount || 0}
        activeApp={selectedApp}
        visible={showFloatingWidget}
        onClose={() => setShowFloatingWidget(false)}
      />

      <ScrollView
        style={styles.container}
        contentContainerStyle={styles.contentContainer}
        showsVerticalScrollIndicator={false}
      >
        {/* 1. Header */}
        <View style={styles.header}>
          <View style={styles.headerLeft}>
            <Text style={styles.greetingLabel}>SCROLLMETER DASHBOARD</Text>
            <Text style={styles.userName}>Live Distance Tracker</Text>
          </View>

          <TouchableOpacity style={styles.resetCircleButton} onPress={handleResetData}>
            <Ionicons name="refresh" size={20} color={Colors.charcoal} />
          </TouchableOpacity>
        </View>

        {/* 2. Floating Widget Toggle Banner */}
        <TouchableOpacity
          style={[styles.widgetBanner, showFloatingWidget && styles.widgetBannerActive]}
          onPress={() => setShowFloatingWidget(!showFloatingWidget)}
          activeOpacity={0.85}
        >
          <Ionicons
            name={showFloatingWidget ? 'eye' : 'eye-off'}
            size={22}
            color={showFloatingWidget ? Colors.white : Colors.vibrantRed}
          />
          <View style={styles.widgetTextCol}>
            <Text style={[styles.widgetTitle, showFloatingWidget && styles.widgetTitleActive]}>
              {showFloatingWidget ? 'Pinned Score Widget Active' : 'Enable Pinned Score Widget'}
            </Text>
            <Text style={[styles.widgetSub, showFloatingWidget && styles.widgetSubActive]}>
              {showFloatingWidget ? 'Drag the floating pill anywhere on screen' : 'Tap to show Google Pinned style widget'}
            </Text>
          </View>
        </TouchableOpacity>

        {/* 3. Hero Real Distance Metric Card (Starts at 0.00m) */}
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
                <Text style={styles.bentoLabel}>SWIPES</Text>
                <Text style={styles.bentoValue}>{todayStats?.scrollCount || 0}</Text>
              </View>
            </View>

            <View style={styles.bentoCard}>
              <View style={styles.bentoIconBadge}>
                <Ionicons name="hardware-chip-outline" size={16} color={Colors.vibrantRed} />
              </View>
              <View style={styles.bentoTextGroup}>
                <Text style={styles.bentoLabel}>SCALE</Text>
                <Text style={styles.bentoValue}>{(screenSpecs.metersPerPixel * 1000).toFixed(3)} mm/px</Text>
              </View>
            </View>
          </View>

          {/* Info Box */}
          <View style={styles.alertInfoBox}>
            <Ionicons name="information-circle-outline" size={18} color={Colors.charcoal} />
            <Text style={styles.alertInfoText}>
              Configured for {phoneSize}" display ({screenSpecs.physicalHeightMm.toFixed(1)} mm display height).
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

        {/* 5. Platform Selector Tabs */}
        <Text style={styles.sectionHeader}>SELECT APP PLATFORM</Text>
        <View style={styles.platformTabs}>
          {(['instagram', 'youtube', 'tiktok'] as const).map((app) => {
            const isActive = selectedApp === app;
            return (
              <TouchableOpacity
                key={app}
                style={[styles.platformTab, isActive && { backgroundColor: Colors.charcoal }]}
                onPress={() => setSelectedApp(app)}
              >
                <Ionicons
                  name={
                    app === 'instagram'
                      ? 'logo-instagram'
                      : app === 'youtube'
                      ? 'logo-youtube'
                      : 'logo-tiktok'
                  }
                  size={18}
                  color={isActive ? Colors.white : Colors.textSecondary}
                />
                <Text style={[styles.platformTabText, isActive && styles.platformTabTextActive]}>
                  {app.toUpperCase()}
                </Text>
              </TouchableOpacity>
            );
          })}
        </View>

        {/* 6. Interactive Reel Swipe Pad */}
        <Text style={styles.sectionHeader}>{getAppTitle().toUpperCase()} REELS SIMULATOR</Text>
        <View style={styles.swipePad} {...reelPanResponder.panHandlers}>
          <Ionicons
            name={
              selectedApp === 'instagram'
                ? 'logo-instagram'
                : selectedApp === 'youtube'
                ? 'logo-youtube'
                : 'logo-tiktok'
            }
            size={36}
            color={
              selectedApp === 'instagram'
                ? Colors.instagram
                : selectedApp === 'youtube'
                ? Colors.youtube
                : Colors.tiktok
            }
          />
          <Text style={styles.swipePadTitle}>Swipe Up / Down Here</Text>
          <Text style={styles.swipePadSubtitle}>
            Drag your finger to simulate swiping reels on a {phoneSize}" phone screen. The floating pinned score widget updates live!
          </Text>
          {lastSwipeDelta > 0 && (
            <View style={styles.deltaBadge}>
              <Text style={styles.deltaBadgeText}>+{lastSwipeDelta.toFixed(3)} m</Text>
            </View>
          )}
        </View>
      </ScrollView>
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
  widgetBanner: {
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
  widgetBannerActive: {
    backgroundColor: Colors.charcoal,
    borderColor: Colors.charcoal,
  },
  widgetTextCol: {
    flex: 1,
  },
  widgetTitle: {
    fontSize: 14,
    fontWeight: '800',
    color: Colors.charcoal,
  },
  widgetTitleActive: {
    color: Colors.white,
  },
  widgetSub: {
    fontSize: 11,
    fontWeight: '600',
    color: Colors.textSecondary,
    marginTop: 1,
  },
  widgetSubActive: {
    color: Colors.grayGreen,
  },
  heroCard: {
    backgroundColor: Colors.white,
    borderRadius: 40,
    padding: 24,
    marginBottom: 20,
    borderWidth: 1,
    borderColor: Colors.cardBorder,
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
  platformTabs: {
    flexDirection: 'row',
    gap: 8,
    marginBottom: 16,
  },
  platformTab: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 8,
    paddingVertical: 12,
    borderRadius: 20,
    backgroundColor: Colors.white,
    borderWidth: 1,
    borderColor: Colors.cardBorder,
  },
  platformTabText: {
    fontSize: 11,
    fontWeight: '800',
    color: Colors.textSecondary,
  },
  platformTabTextActive: {
    color: Colors.white,
  },
  swipePad: {
    height: 180,
    backgroundColor: Colors.white,
    borderRadius: 28,
    borderWidth: 2,
    borderColor: Colors.cardBorder,
    borderStyle: 'dashed',
    alignItems: 'center',
    justifyContent: 'center',
    padding: 20,
    position: 'relative',
  },
  swipePadTitle: {
    fontSize: 16,
    fontWeight: '800',
    color: Colors.charcoal,
    marginTop: 10,
  },
  swipePadSubtitle: {
    fontSize: 12,
    fontWeight: '600',
    color: Colors.textSecondary,
    textAlign: 'center',
    marginTop: 4,
  },
  deltaBadge: {
    position: 'absolute',
    bottom: 12,
    backgroundColor: Colors.vibrantRed,
    paddingHorizontal: 12,
    paddingVertical: 4,
    borderRadius: 12,
  },
  deltaBadgeText: {
    fontSize: 11,
    fontWeight: '900',
    color: Colors.white,
  },
});
