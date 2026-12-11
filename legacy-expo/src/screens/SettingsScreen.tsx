import React, { useState, useEffect } from 'react';
import { StyleSheet, Text, View, ScrollView, SafeAreaView, TouchableOpacity, Alert } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { Colors } from '../assets/colors';
import ScrollService from '../services/ScrollNativeModule';
import { PHONE_PRESETS } from '../utils/ScreenSizeCalculator';

export default function SettingsScreen() {
  const [currentPhoneSize, setCurrentPhoneSize] = useState<number>(6.7);

  useEffect(() => {
    setCurrentPhoneSize(ScrollService.getPhoneSize());
  }, []);

  const handleSelectSize = (size: number) => {
    setCurrentPhoneSize(size);
    ScrollService.setPhoneSize(size);
  };

  const handleResetData = () => {
    Alert.alert(
      'Reset Statistics',
      'Are you sure you want to reset all daily and lifetime scroll tracking data?',
      [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Reset All Data',
          style: 'destructive',
          onPress: async () => {
            await ScrollService.resetStatistics();
          },
        },
      ]
    );
  };

  return (
    <SafeAreaView style={styles.safeArea}>
      <ScrollView contentContainerStyle={styles.container} showsVerticalScrollIndicator={false}>
        {/* Header */}
        <View style={styles.header}>
          <Text style={styles.headerSubtitle}>PREFERENCES & CONFIG</Text>
          <Text style={styles.headerTitle}>Settings</Text>
        </View>

        {/* Screen Size Setting (40px card) */}
        <Text style={styles.sectionTitle}>MOBILE DISPLAY SIZE CONFIGURATION</Text>
        <View style={styles.card}>
          <Text style={styles.cardTitle}>Default Phone Screen Size</Text>
          <Text style={styles.cardSub}>
            Scroll distance in meters is calculated using your physical display height. Select your device model or diagonal screen size below:
          </Text>

          <View style={styles.presetCol}>
            {PHONE_PRESETS.map((preset) => {
              const isActive = currentPhoneSize === preset.diagonalInches;
              return (
                <TouchableOpacity
                  key={preset.id}
                  style={[styles.presetItem, isActive && styles.presetItemActive]}
                  onPress={() => handleSelectSize(preset.diagonalInches)}
                >
                  <Ionicons
                    name={isActive ? 'radio-button-on' : 'radio-button-off'}
                    size={20}
                    color={isActive ? Colors.vibrantRed : Colors.grayGreen}
                  />
                  <Text style={[styles.presetText, isActive && styles.presetTextActive]}>
                    {preset.name}
                  </Text>
                </TouchableOpacity>
              );
            })}
          </View>
        </View>

        {/* Data & Privacy */}
        <Text style={styles.sectionTitle}>DATA & PRIVACY</Text>
        <View style={styles.card}>
          <TouchableOpacity style={styles.actionRow} onPress={handleResetData}>
            <Ionicons name="trash-outline" size={20} color={Colors.vibrantRed} />
            <Text style={styles.actionTextDanger}>Reset All Scroll Data</Text>
          </TouchableOpacity>
        </View>

        {/* App Information */}
        <Text style={styles.sectionTitle}>ABOUT</Text>
        <View style={styles.card}>
          <View style={styles.infoRow}>
            <Text style={styles.infoLabel}>App Version</Text>
            <Text style={styles.infoValue}>1.0.0 (Expo Managed)</Text>
          </View>
          <View style={styles.divider} />
          <View style={styles.infoRow}>
            <Text style={styles.infoLabel}>Engine</Text>
            <Text style={styles.infoValue}>Physical Pixel-to-Meter Calculator</Text>
          </View>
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
    paddingHorizontal: 20,
    paddingTop: 56,
    paddingBottom: 100,
  },
  header: {
    marginBottom: 20,
  },
  headerSubtitle: {
    fontSize: 12,
    fontWeight: '800',
    color: Colors.grayGreen,
    letterSpacing: 1.5,
  },
  headerTitle: {
    fontSize: 30,
    fontWeight: '900',
    color: Colors.charcoal,
    marginTop: 2,
  },
  sectionTitle: {
    fontSize: 12,
    fontWeight: '800',
    color: Colors.grayGreen,
    letterSpacing: 1.2,
    marginBottom: 12,
    marginTop: 8,
  },
  card: {
    backgroundColor: Colors.white,
    borderRadius: 40,
    padding: 24,
    borderWidth: 1,
    borderColor: Colors.cardBorder,
    marginBottom: 20,
  },
  cardTitle: {
    fontSize: 18,
    fontWeight: '800',
    color: Colors.charcoal,
  },
  cardSub: {
    fontSize: 12,
    fontWeight: '600',
    color: Colors.textSecondary,
    marginTop: 4,
    marginBottom: 16,
    lineHeight: 18,
  },
  presetCol: {
    gap: 8,
  },
  presetItem: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    paddingVertical: 12,
    paddingHorizontal: 16,
    borderRadius: 20,
    backgroundColor: Colors.bg,
    borderWidth: 1,
    borderColor: Colors.cardBorder,
  },
  presetItemActive: {
    backgroundColor: 'rgba(202, 0, 19, 0.05)',
    borderColor: Colors.vibrantRed,
  },
  presetText: {
    fontSize: 14,
    fontWeight: '700',
    color: Colors.charcoal,
  },
  presetTextActive: {
    color: Colors.vibrantRed,
    fontWeight: '800',
  },
  actionRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    paddingVertical: 4,
  },
  actionTextDanger: {
    fontSize: 15,
    fontWeight: '800',
    color: Colors.vibrantRed,
  },
  infoRow: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    paddingVertical: 8,
  },
  infoLabel: {
    fontSize: 13,
    fontWeight: '700',
    color: Colors.grayGreen,
  },
  infoValue: {
    fontSize: 13,
    fontWeight: '800',
    color: Colors.charcoal,
  },
  divider: {
    height: 1,
    backgroundColor: Colors.cardBorder,
    marginVertical: 8,
  },
});
