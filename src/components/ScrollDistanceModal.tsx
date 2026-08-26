import React, { useState, useEffect } from 'react';
import {
  Modal,
  View,
  Text,
  StyleSheet,
  TouchableOpacity,
  PanResponder,
  ScrollView,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { Colors } from '../assets/colors';
import ScrollService from '../services/ScrollNativeModule';
import { PHONE_PRESETS, getPhysicalScreenDimensions } from '../utils/ScreenSizeCalculator';

interface ScrollDistanceModalProps {
  visible: boolean;
  onClose: () => void;
  platform?: 'instagram' | 'youtube' | 'tiktok';
}

export const ScrollDistanceModal: React.FC<ScrollDistanceModalProps> = ({
  visible,
  onClose,
  platform = 'instagram',
}) => {
  const [selectedApp, setSelectedApp] = useState<'instagram' | 'youtube' | 'tiktok'>(platform);
  const [phoneSize, setPhoneSizeState] = useState<number>(6.7);
  const [sessionMeters, setSessionMeters] = useState<number>(0);
  const [sessionSwipes, setSessionSwipes] = useState<number>(0);
  const [lastSwipeDelta, setLastSwipeDelta] = useState<number>(0);

  useEffect(() => {
    setSelectedApp(platform);
  }, [platform]);

  useEffect(() => {
    const currentSize = ScrollService.getPhoneSize();
    setPhoneSizeState(currentSize);
  }, [visible]);

  const handleSelectSize = (size: number) => {
    setPhoneSizeState(size);
    ScrollService.setPhoneSize(size);
  };

  // PanResponder to track interactive reel swipe drag gestures
  const panResponder = PanResponder.create({
    onStartShouldSetPanResponder: () => true,
    onMoveShouldSetPanResponder: () => true,
    onPanResponderMove: (evt, gestureState) => {
      const deltaY = Math.abs(gestureState.dy);
      if (deltaY > 5) {
        const addedMeters = ScrollService.recordScrollGesture(deltaY, selectedApp);
        setSessionMeters((prev) => Number((prev + addedMeters).toFixed(3)));
        setLastSwipeDelta(Number(addedMeters.toFixed(3)));
      }
    },
    onPanResponderRelease: (evt, gestureState) => {
      if (Math.abs(gestureState.dy) > 20) {
        setSessionSwipes((prev) => prev + 1);
      }
    },
  });

  const dimensionsInfo = getPhysicalScreenDimensions(phoneSize);

  const getPlatformTitle = () => {
    switch (selectedApp) {
      case 'instagram':
        return 'Instagram Reels Calculator';
      case 'youtube':
        return 'YouTube Shorts Calculator';
      case 'tiktok':
        return 'TikTok Feed Calculator';
      default:
        return 'Reels Distance Calculator';
    }
  };

  const getPlatformColor = () => {
    switch (selectedApp) {
      case 'instagram':
        return Colors.instagram;
      case 'youtube':
        return Colors.youtube;
      case 'tiktok':
        return Colors.tiktok;
      default:
        return Colors.vibrantRed;
    }
  };

  return (
    <Modal visible={visible} animationType="slide" transparent>
      <View style={styles.overlay}>
        <View style={styles.container}>
          {/* Header */}
          <View style={styles.header}>
            <View style={styles.headerTitleRow}>
              <Ionicons name="phone-portrait-outline" size={24} color={getPlatformColor()} />
              <Text style={styles.headerTitle}>{getPlatformTitle()}</Text>
            </View>
            <TouchableOpacity onPress={onClose} style={styles.closeButton}>
              <Ionicons name="close" size={20} color={Colors.charcoal} />
            </TouchableOpacity>
          </View>

          <ScrollView showsVerticalScrollIndicator={false} contentContainerStyle={styles.scrollContent}>
            {/* Phone Screen Size Selector */}
            <Text style={styles.sectionLabel}>SELECT MOBILE PHONE DISPLAY SIZE</Text>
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

            {/* Screen Specs Specs Box */}
            <View style={styles.specCard}>
              <View style={styles.specItem}>
                <Text style={styles.specTitle}>Diagonal</Text>
                <Text style={styles.specValue}>{dimensionsInfo.diagonalInches}"</Text>
              </View>
              <View style={styles.specDivider} />
              <View style={styles.specItem}>
                <Text style={styles.specTitle}>Physical Height</Text>
                <Text style={styles.specValue}>{dimensionsInfo.physicalHeightMm.toFixed(1)} mm</Text>
              </View>
              <View style={styles.specDivider} />
              <View style={styles.specItem}>
                <Text style={styles.specTitle}>Scale</Text>
                <Text style={styles.specValue}>{(dimensionsInfo.metersPerPixel * 1000).toFixed(3)} mm/px</Text>
              </View>
            </View>

            {/* Platform Selector Tabs */}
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
                      size={16}
                      color={isActive ? Colors.white : Colors.textSecondary}
                    />
                    <Text style={[styles.platformTabText, isActive && styles.platformTabTextActive]}>
                      {app.toUpperCase()}
                    </Text>
                  </TouchableOpacity>
                );
              })}
            </View>

            {/* Live Real-time Calculator Metrics */}
            <View style={styles.metricsBox}>
              <View style={styles.metricBig}>
                <Text style={styles.metricBigLabel}>PHYSICAL DISTANCE SCROLLED</Text>
                <Text style={styles.metricBigValue}>{sessionMeters.toFixed(2)} <Text style={styles.unitText}>meters</Text></Text>
              </View>

              <View style={styles.metricsRow}>
                <View style={styles.subMetricCard}>
                  <Text style={styles.subMetricLabel}>Total Swipes</Text>
                  <Text style={styles.subMetricValue}>{sessionSwipes}</Text>
                </View>
                <View style={styles.subMetricCard}>
                  <Text style={styles.subMetricLabel}>Last Swipe</Text>
                  <Text style={styles.subMetricValue}>+{lastSwipeDelta.toFixed(3)} m</Text>
                </View>
              </View>
            </View>

            {/* Interactive Reel Swipe Pad */}
            <Text style={styles.sectionLabel}>REELS SWIPE SIMULATOR</Text>
            <View style={styles.swipePad} {...panResponder.panHandlers}>
              <Ionicons name="swap-vertical" size={32} color={getPlatformColor()} />
              <Text style={styles.swipePadTitle}>Swipe Up / Down Here</Text>
              <Text style={styles.swipePadSubtitle}>
                Drag your finger to simulate scrolling reels on a {phoneSize}" phone. Physical distance is calculated live!
              </Text>
            </View>
          </ScrollView>

          {/* Footer Close CTA */}
          <TouchableOpacity style={[styles.doneButton, { backgroundColor: Colors.vibrantRed }]} onPress={onClose}>
            <Text style={styles.doneButtonText}>SAVE & CLOSE CALCULATOR</Text>
          </TouchableOpacity>
        </View>
      </View>
    </Modal>
  );
};

const styles = StyleSheet.create({
  overlay: {
    flex: 1,
    backgroundColor: 'rgba(23, 30, 25, 0.65)',
    justifyContent: 'flex-end',
  },
  container: {
    backgroundColor: Colors.bg,
    borderTopLeftRadius: 40,
    borderTopRightRadius: 40,
    maxHeight: '90%',
    padding: 24,
    paddingBottom: 36,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginBottom: 16,
  },
  headerTitleRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
  },
  headerTitle: {
    fontSize: 18,
    fontWeight: '900',
    color: Colors.charcoal,
  },
  closeButton: {
    width: 36,
    height: 36,
    borderRadius: 18,
    backgroundColor: Colors.white,
    alignItems: 'center',
    justifyContent: 'center',
    borderWidth: 1,
    borderColor: Colors.cardBorder,
  },
  scrollContent: {
    paddingBottom: 16,
  },
  sectionLabel: {
    fontSize: 10,
    fontWeight: '800',
    color: Colors.grayGreen,
    letterSpacing: 1,
    marginBottom: 8,
    marginTop: 12,
  },
  presetRow: {
    flexDirection: 'row',
    gap: 8,
    marginBottom: 12,
  },
  presetChip: {
    flex: 1,
    paddingVertical: 10,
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
  specCard: {
    flexDirection: 'row',
    backgroundColor: Colors.white,
    borderRadius: 24,
    padding: 16,
    borderWidth: 1,
    borderColor: Colors.cardBorder,
    marginBottom: 16,
    justifyContent: 'space-around',
    alignItems: 'center',
  },
  specItem: {
    alignItems: 'center',
  },
  specTitle: {
    fontSize: 10,
    fontWeight: '700',
    color: Colors.grayGreen,
    textTransform: 'uppercase',
  },
  specValue: {
    fontSize: 14,
    fontWeight: '900',
    color: Colors.charcoal,
    marginTop: 2,
  },
  specDivider: {
    width: 1,
    height: 24,
    backgroundColor: Colors.cardBorder,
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
    gap: 6,
    paddingVertical: 10,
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
  metricsBox: {
    backgroundColor: Colors.white,
    borderRadius: 24,
    padding: 20,
    borderWidth: 1,
    borderColor: Colors.cardBorder,
    marginBottom: 16,
  },
  metricBig: {
    alignItems: 'center',
    marginBottom: 16,
  },
  metricBigLabel: {
    fontSize: 10,
    fontWeight: '800',
    color: Colors.grayGreen,
    letterSpacing: 1,
  },
  metricBigValue: {
    fontSize: 36,
    fontWeight: '900',
    color: Colors.vibrantRed,
    marginTop: 4,
  },
  unitText: {
    fontSize: 16,
    fontWeight: '700',
    color: Colors.charcoal,
  },
  metricsRow: {
    flexDirection: 'row',
    gap: 12,
  },
  subMetricCard: {
    flex: 1,
    backgroundColor: 'rgba(238, 235, 227, 0.5)',
    borderRadius: 16,
    padding: 12,
    alignItems: 'center',
  },
  subMetricLabel: {
    fontSize: 11,
    fontWeight: '700',
    color: Colors.textSecondary,
  },
  subMetricValue: {
    fontSize: 16,
    fontWeight: '900',
    color: Colors.charcoal,
    marginTop: 2,
  },
  swipePad: {
    height: 160,
    backgroundColor: Colors.white,
    borderRadius: 24,
    borderWidth: 2,
    borderColor: Colors.cardBorder,
    borderStyle: 'dashed',
    alignItems: 'center',
    justifyContent: 'center',
    padding: 16,
  },
  swipePadTitle: {
    fontSize: 16,
    fontWeight: '800',
    color: Colors.charcoal,
    marginTop: 8,
  },
  swipePadSubtitle: {
    fontSize: 12,
    fontWeight: '600',
    color: Colors.textSecondary,
    textAlign: 'center',
    marginTop: 4,
  },
  doneButton: {
    borderRadius: 24,
    paddingVertical: 16,
    alignItems: 'center',
    marginTop: 12,
  },
  doneButtonText: {
    fontSize: 14,
    fontWeight: '900',
    color: Colors.white,
    letterSpacing: 1,
  },
});
