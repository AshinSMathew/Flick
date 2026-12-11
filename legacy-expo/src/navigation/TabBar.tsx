import React from 'react';
import { View, StyleSheet, TouchableOpacity, Platform } from 'react-native';
import { BottomTabBarProps } from '@react-navigation/bottom-tabs';
import { Ionicons } from '@expo/vector-icons';
import { Colors } from '../assets/colors';

export const CustomTabBar = ({ state, descriptors, navigation }: BottomTabBarProps) => {
  return (
    <View style={styles.navWrapper}>
      <View style={styles.navBar}>
        {state.routes.map((route, index) => {
          const isFocused = state.index === index;

          const onPress = () => {
            const event = navigation.emit({
              type: 'tabPress',
              target: route.key,
              canPreventDefault: true,
            });

            if (!isFocused && !event.defaultPrevented) {
              navigation.navigate(route.name);
            }
          };

          let iconName: keyof typeof Ionicons.glyphMap = 'grid-outline';
          if (route.name === 'Home') iconName = isFocused ? 'grid' : 'grid-outline';
          else if (route.name === 'Statistics') iconName = isFocused ? 'stats-chart' : 'stats-chart-outline';
          else if (route.name === 'Comparisons') iconName = isFocused ? 'map' : 'map-outline';
          else if (route.name === 'Achievements') iconName = isFocused ? 'trophy' : 'trophy-outline';
          else if (route.name === 'Settings') iconName = isFocused ? 'settings' : 'settings-outline';

          return (
            <TouchableOpacity
              key={route.key}
              style={styles.navItem}
              onPress={onPress}
              activeOpacity={0.7}
            >
              <Ionicons
                name={iconName}
                size={22}
                color={isFocused ? Colors.white : Colors.grayGreen}
              />
            </TouchableOpacity>
          );
        })}
      </View>
    </View>
  );
};

export default CustomTabBar;

const styles = StyleSheet.create({
  navWrapper: {
    position: 'absolute',
    bottom: Platform.OS === 'ios' ? 24 : 12,
    left: 12,
    right: 12,
    alignItems: 'center',
  },
  navBar: {
    flexDirection: 'row',
    backgroundColor: Colors.charcoal,
    height: 64,
    borderRadius: 32,
    paddingHorizontal: 12,
    alignItems: 'center',
    justifyContent: 'space-around',
    width: '100%',
  },
  navItem: {
    width: 48,
    height: 48,
    borderRadius: 24,
    alignItems: 'center',
    justifyContent: 'center',
  },
});
