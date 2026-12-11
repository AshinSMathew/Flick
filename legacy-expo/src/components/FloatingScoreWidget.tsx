import React, { useRef, useState } from 'react';
import {
  StyleSheet,
  Text,
  View,
  PanResponder,
  Animated,
  TouchableOpacity,
  Dimensions,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { Colors } from '../assets/colors';

interface FloatingScoreWidgetProps {
  distanceMeters: number;
  swipeCount: number;
  activeApp?: string;
  visible?: boolean;
  onClose?: () => void;
}

const { width: SCREEN_WIDTH, height: SCREEN_HEIGHT } = Dimensions.get('window');

export const FloatingScoreWidget: React.FC<FloatingScoreWidgetProps> = ({
  distanceMeters,
  swipeCount,
  activeApp = 'REELS',
  visible = true,
  onClose,
}) => {
  const [isMinimized, setIsMinimized] = useState(false);

  // Position animated value for smooth dragging
  const pan = useRef(new Animated.ValueXY({ x: SCREEN_WIDTH - 180, y: 140 })).current;

  const panResponder = useRef(
    PanResponder.create({
      onStartShouldSetPanResponder: () => true,
      onMoveShouldSetPanResponder: () => true,
      onPanResponderGrant: () => {
        pan.setOffset({
          x: (pan.x as any)._value,
          y: (pan.y as any)._value,
        });
        pan.setValue({ x: 0, y: 0 });
      },
      onPanResponderMove: Animated.event([null, { dx: pan.x, dy: pan.y }], {
        useNativeDriver: false,
      }),
      onPanResponderRelease: () => {
        pan.flattenOffset();
      },
    })
  ).current;

  if (!visible) return null;

  return (
    <Animated.View
      style={[
        styles.floatingContainer,
        {
          transform: [{ translateX: pan.x }, { translateY: pan.y }],
        },
      ]}
      {...panResponder.panHandlers}
    >
      {isMinimized ? (
        // Minimized Google Pinned Score Badge Style (3-1 circular style)
        <TouchableOpacity
          style={styles.minimizedBadge}
          onPress={() => setIsMinimized(false)}
          activeOpacity={0.9}
        >
          <View style={styles.badgeRedDot} />
          <Text style={styles.badgeText}>{distanceMeters.toFixed(1)}m</Text>
        </TouchableOpacity>
      ) : (
        // Expanded Google Pinned Score Floating Pill Style
        <View style={styles.floatingPill}>
          <TouchableOpacity
            style={styles.pillHeader}
            onPress={() => setIsMinimized(true)}
            activeOpacity={0.8}
          >
            <View style={styles.appTag}>
              <Text style={styles.appTagText}>{activeApp.toUpperCase()}</Text>
            </View>
            <Ionicons name="contract" size={14} color={Colors.grayGreen} />
          </TouchableOpacity>

          <View style={styles.pillBody}>
            <Ionicons name="speedometer-outline" size={18} color={Colors.vibrantRed} />
            <Text style={styles.distanceValue}>{distanceMeters.toFixed(2)}</Text>
            <Text style={styles.unitText}>m</Text>
          </View>

          <View style={styles.pillFooter}>
            <Text style={styles.swipesText}>{swipeCount} swipes</Text>
            {onClose && (
              <TouchableOpacity onPress={onClose} style={styles.closeBtn}>
                <Ionicons name="close-circle" size={16} color={Colors.grayGreen} />
              </TouchableOpacity>
            )}
          </View>
        </View>
      )}
    </Animated.View>
  );
};

const styles = StyleSheet.create({
  floatingContainer: {
    position: 'absolute',
    top: 0,
    left: 0,
    zIndex: 9999,
    elevation: 10,
  },
  // Google Pinned Score Minimized Circular Badge
  minimizedBadge: {
    flexDirection: 'row',
    alignItems: 'center',
    backgroundColor: Colors.charcoal,
    paddingHorizontal: 12,
    paddingVertical: 8,
    borderRadius: 24,
    borderWidth: 2,
    borderColor: Colors.vibrantRed,
    shadowColor: '#000',
    shadowOffset: { width: 0, height: 6 },
    shadowOpacity: 0.25,
    shadowRadius: 10,
    elevation: 8,
    gap: 6,
  },
  badgeRedDot: {
    width: 8,
    height: 8,
    borderRadius: 4,
    backgroundColor: Colors.vibrantRed,
  },
  badgeText: {
    fontSize: 13,
    fontWeight: '900',
    color: Colors.white,
  },

  // Google Pinned Score Expanded Pill Card
  floatingPill: {
    backgroundColor: Colors.charcoal,
    borderRadius: 24,
    padding: 12,
    borderWidth: 2,
    borderColor: Colors.vibrantRed,
    width: 170,
    shadowColor: '#000',
    shadowOffset: { width: 0, height: 8 },
    shadowOpacity: 0.3,
    shadowRadius: 12,
    elevation: 8,
  },
  pillHeader: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginBottom: 6,
  },
  appTag: {
    backgroundColor: Colors.vibrantRed,
    paddingHorizontal: 8,
    paddingVertical: 2,
    borderRadius: 10,
  },
  appTagText: {
    fontSize: 9,
    fontWeight: '900',
    color: Colors.white,
    letterSpacing: 0.8,
  },
  pillBody: {
    flexDirection: 'row',
    alignItems: 'baseline',
    gap: 4,
    marginVertical: 2,
  },
  distanceValue: {
    fontSize: 22,
    fontWeight: '900',
    color: Colors.white,
  },
  unitText: {
    fontSize: 13,
    fontWeight: '700',
    color: Colors.grayGreen,
  },
  pillFooter: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginTop: 4,
  },
  swipesText: {
    fontSize: 10,
    fontWeight: '700',
    color: Colors.grayGreen,
  },
  closeBtn: {
    padding: 2,
  },
});
