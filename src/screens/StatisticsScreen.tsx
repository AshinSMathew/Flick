import React, { useState } from 'react';
import {
  View,
  Text,
  StyleSheet,
  ScrollView,
  TouchableOpacity,
  RefreshControl,
  StatusBar,
  Dimensions,
} from 'react-native';
import { LinearGradient } from 'expo-linear-gradient';
import * as Haptics from 'expo-haptics';
import { BarChart, PieChart } from 'react-native-gifted-charts';

import { Colors } from '../assets/colors';
import { Typography } from '../assets/typography';
import { useScrollStats } from '../hooks/useScrollStats';
import { formatDistance, formatDuration, formatScrollCount, dayLabel } from '../utils/distanceFormatter';

const { width } = Dimensions.get('window');
const CHART_WIDTH = width - 40;

type Period = 'today' | 'week' | 'month' | 'lifetime';

const renderTopLabel = (distanceMeters: number) => (
  <Text style={styles.topLabelText}>
    {distanceMeters >= 1000
      ? (distanceMeters / 1000).toFixed(1) + 'k'
      : distanceMeters.toFixed(0)}
  </Text>
);

const PieCenter: React.FC<{ totalValue: string }> = ({ totalValue }) => (
  <View style={styles.pieCenter}>
    <Text style={[Typography.label, styles.pieLabel]}>Total</Text>
    <Text style={[Typography.h4, styles.pieValue]}>{totalValue}</Text>
  </View>
);

export default function StatisticsScreen() {
  const [period, setPeriod] = useState<Period>('week');
  const { today, lifetime, weekly, monthly, isLoading, refresh } = useScrollStats(10000);

  const currentData = period === 'month' ? monthly : weekly;

  const barData = currentData.map(d => ({
    value: parseFloat((d.distanceMeters).toFixed(1)),
    label: dayLabel(d.date),
    frontColor: Colors.primary,
    gradientColor: Colors.cyan,
    topLabelComponent: () => renderTopLabel(d.distanceMeters),
  }));

  const totalForPeriod =
    period === 'today' ? today.distanceMeters
    : period === 'lifetime' ? lifetime.distanceMeters
    : currentData.reduce((acc, d) => acc + d.distanceMeters, 0);

  const scrollsForPeriod =
    period === 'today' ? today.scrollCount
    : period === 'lifetime' ? lifetime.scrollCount
    : currentData.reduce((acc, d) => acc + d.scrollCount, 0);

  const durationForPeriod =
    period === 'today' ? today.sessionDuration
    : period === 'lifetime' ? lifetime.sessionDuration
    : 0;

  const pieData = period === 'today'
    ? [
        { value: today.instagramDistance, color: Colors.instagram, text: 'IG' },
        { value: today.youtubeDistance, color: Colors.youtube, text: 'YT' },
        { value: today.tiktokDistance, color: Colors.tiktok, text: 'TT' },
      ].filter(d => d.value > 0)
    : currentData.reduce(
        (acc, d) => {
          acc[0].value += d.instagramDistance;
          acc[1].value += d.youtubeDistance;
          acc[2].value += d.tiktokDistance;
          return acc;
        },
        [
          { value: 0, color: Colors.instagram, text: 'IG' },
          { value: 0, color: Colors.youtube, text: 'YT' },
          { value: 0, color: Colors.tiktok, text: 'TT' },
        ]
      ).filter(d => d.value > 0);

  const { value: distVal, unit: distUnit } = formatDistance(totalForPeriod);

  const PERIODS: { key: Period; label: string }[] = [
    { key: 'today', label: 'Today' },
    { key: 'week', label: 'Week' },
    { key: 'month', label: 'Month' },
    { key: 'lifetime', label: 'All Time' },
  ];

  const renderPieCenter = () => <PieCenter totalValue={formatDistance(totalForPeriod).value} />;

  return (
    <View style={styles.root}>
      <StatusBar barStyle="light-content" backgroundColor={Colors.bg} />
      <ScrollView
        showsVerticalScrollIndicator={false}
        refreshControl={<RefreshControl refreshing={isLoading} onRefresh={refresh} tintColor={Colors.primary} />}
        contentContainerStyle={styles.content}
      >
        {/* Header */}
        <View style={styles.header}>
          <Text style={[Typography.h1, styles.title]}>Statistics</Text>
          <Text style={[Typography.body, styles.subtitle]}>Your scrolling history</Text>
        </View>

        {/* Period Toggle */}
        <View style={styles.toggleRow}>
          {PERIODS.map(p => (
            <TouchableOpacity
              key={p.key}
              style={[styles.toggleBtn, period === p.key && styles.toggleBtnActive]}
              onPress={() => {
                Haptics.selectionAsync();
                setPeriod(p.key);
              }}
              activeOpacity={0.8}
            >

              {period === p.key ? (
                <LinearGradient
                  colors={[Colors.primary, Colors.cyan]}
                  start={{ x: 0, y: 0 }}
                  end={{ x: 1, y: 0 }}
                  style={styles.toggleGradient}
                >
                  <Text style={[Typography.label, styles.toggleTextActive]}>{p.label}</Text>
                </LinearGradient>
              ) : (
                <Text style={[Typography.label, styles.toggleText]}>{p.label}</Text>
              )}
            </TouchableOpacity>
          ))}
        </View>

        {/* Summary Cards */}
        <View style={styles.summaryRow}>
          <View style={styles.summaryCard}>
            <Text style={[Typography.label, styles.summaryLabel]}>Distance</Text>
            <Text style={[Typography.h2, styles.summaryValue]}>{distVal}</Text>
            <Text style={[Typography.bodySmall, styles.summaryUnit]}>{distUnit}</Text>
          </View>
          <View style={styles.summaryCard}>
            <Text style={[Typography.label, styles.summaryLabel]}>Scrolls</Text>
            <Text style={[Typography.h2, styles.summaryValue]}>{formatScrollCount(scrollsForPeriod)}</Text>
          </View>
          <View style={styles.summaryCard}>
            <Text style={[Typography.label, styles.summaryLabel]}>Time</Text>
            <Text style={[Typography.h2, styles.summaryValue]}>{formatDuration(durationForPeriod)}</Text>
          </View>
        </View>

        {/* Bar Chart */}
        {(period === 'week' || period === 'month') && barData.length > 0 && (
          <View style={styles.chartCard}>
            <Text style={[Typography.h3, styles.chartTitle]}>Distance Per Day</Text>
            <BarChart
              data={barData}
              width={CHART_WIDTH - 48}
              height={180}
              barWidth={period === 'week' ? 28 : 16}
              spacing={period === 'week' ? 18 : 10}
              roundedTop
              noOfSections={4}
              yAxisThickness={0}
              xAxisThickness={1}
              xAxisColor={Colors.border}
              yAxisTextStyle={styles.axisText}
              xAxisLabelTextStyle={styles.axisText}
              isAnimated
              showGradient
              gradientColor={Colors.cyan}
              frontColor={Colors.primary}
              backgroundColor="transparent"
              rulesColor={Colors.border}
              rulesType="solid"
            />
          </View>
        )}

        {/* Pie Chart - App Breakdown */}
        {pieData.length > 0 && (
          <View style={styles.chartCard}>
            <Text style={[Typography.h3, styles.chartTitle]}>App Breakdown</Text>
            <View style={styles.pieRow}>
              <PieChart
                data={pieData}
                radius={80}
                innerRadius={48}
                centerLabelComponent={renderPieCenter}
              />
              <View style={styles.legend}>
                {[
                  { label: 'Instagram', color: Colors.instagram },
                  { label: 'YouTube', color: Colors.youtube },
                  { label: 'TikTok', color: Colors.tiktok },
                ].map(item => (
                  <View key={item.label} style={styles.legendItem}>
                    <View style={[styles.legendDot, { backgroundColor: item.color }]} />
                    <Text style={[Typography.body, styles.legendText]}>{item.label}</Text>
                  </View>
                ))}
              </View>
            </View>
          </View>
        )}

        <View style={styles.bottomSpacer} />
      </ScrollView>
    </View>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, backgroundColor: Colors.bg },
  content: { paddingHorizontal: 20 },
  header: { paddingTop: 60, marginBottom: 24 },
  title: { color: Colors.textPrimary },
  subtitle: { color: Colors.textSecondary, marginTop: 4 },

  toggleRow: {
    flexDirection: 'row',
    backgroundColor: Colors.bgCard,
    borderRadius: 14,
    padding: 4,
    marginBottom: 24,
    gap: 2,
    borderWidth: 1,
    borderColor: Colors.border,
  },
  toggleBtn: { flex: 1, borderRadius: 10, overflow: 'hidden' },
  toggleBtnActive: {},
  toggleGradient: { paddingVertical: 8, alignItems: 'center', borderRadius: 10 },
  toggleText: { color: Colors.textMuted, textAlign: 'center', paddingVertical: 8 },
  toggleTextActive: { color: '#fff' },

  summaryRow: { flexDirection: 'row', gap: 10, marginBottom: 20 },
  summaryCard: {
    flex: 1, backgroundColor: Colors.bgCard, borderRadius: 16, padding: 14,
    borderWidth: 1, borderColor: Colors.border, alignItems: 'center',
  },
  summaryLabel: { color: Colors.textMuted, marginBottom: 4 },
  summaryValue: { color: Colors.textPrimary },
  summaryUnit: { color: Colors.textSecondary },

  chartCard: {
    backgroundColor: Colors.bgCard, borderRadius: 20, padding: 20,
    marginBottom: 16, borderWidth: 1, borderColor: Colors.border,
  },
  chartTitle: { color: Colors.textPrimary, marginBottom: 16 },

  pieRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-around' },
  pieCenter: { alignItems: 'center' },
  pieLabel: { color: Colors.textMuted },
  pieValue: { color: Colors.textPrimary },
  legend: { gap: 10 },
  legendItem: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  legendDot: { width: 10, height: 10, borderRadius: 5 },
  legendText: { color: Colors.textSecondary },
  topLabelText: { color: Colors.textSecondary, fontSize: 9, marginBottom: 2 },
  axisText: { color: Colors.textMuted, fontSize: 10 },
  bottomSpacer: { height: 100 },
});
