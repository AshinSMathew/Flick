import React, { useEffect, useRef } from 'react';
import { Animated, Text, StyleSheet } from 'react-native';
import { Colors } from '../assets/colors';

interface AnimatedCounterProps {
  value: number;
  duration?: number;
  style?: object;
  decimals?: number;
  suffix?: string;
}

const AnimatedCounter: React.FC<AnimatedCounterProps> = ({
  value,
  duration = 800,
  style,
  decimals = 1,
  suffix = '',
}) => {
  const animatedValue = useRef(new Animated.Value(0)).current;
  const displayValue = useRef(0);
  const textRef = useRef<Text>(null);

  useEffect(() => {
    Animated.timing(animatedValue, {
      toValue: value,
      duration,
      useNativeDriver: false,
    }).start();

    animatedValue.addListener(({ value: v }) => {
      displayValue.current = v;
      if (textRef.current) {
        (textRef.current as any).setNativeProps({
          text: v.toFixed(decimals) + suffix,
        });
      }
    });

    return () => animatedValue.removeAllListeners();
  }, [value, duration, decimals, suffix, animatedValue]);

  return (
    <Text ref={textRef} style={[styles.text, style]}>
      {value.toFixed(decimals) + suffix}
    </Text>
  );
};

const styles = StyleSheet.create({
  text: {
    color: Colors.textPrimary,
    fontWeight: '700',
  },
});

export default AnimatedCounter;
