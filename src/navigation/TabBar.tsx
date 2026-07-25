import React from 'react';
import { View, Text, StyleSheet, TouchableOpacity, Dimensions } from 'react-native';
import LinearGradient from 'react-native-linear-gradient';
import { Colors } from '../assets/colors';
import { Typography } from '../assets/typography';

const { width } = Dimensions.get('window');

interface TabBarProps {
  state: any;
  descriptors: any;
  navigation: any;
}

const TAB_ICONS: Record<string, string> = {
  Home: '🏠',
  Statistics: '📊',
  Achievements: '🏆',
  Comparisons: '🌍',
  Settings: '⚙️',
};

const CustomTabBar: React.FC<TabBarProps> = ({ state, descriptors, navigation }) => {
  return (
    <View style={styles.container}>
      <LinearGradient
        colors={['rgba(12,12,24,0.97)', 'rgba(9,9,15,0.99)']}
        style={styles.bar}
      >
        {state.routes.map((route: any, index: number) => {
          const { options } = descriptors[route.key];
          const label = options.tabBarLabel ?? options.title ?? route.name;
          const isFocused = state.index === index;
          const icon = TAB_ICONS[route.name] ?? '●';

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

          return (
            <TouchableOpacity
              key={route.key}
              onPress={onPress}
              activeOpacity={0.7}
              style={styles.tab}
            >
              {isFocused ? (
                <LinearGradient
                  colors={[Colors.primary, Colors.cyan]}
                  start={{ x: 0, y: 0 }}
                  end={{ x: 1, y: 1 }}
                  style={styles.activeTab}
                >
                  <Text style={styles.icon}>{icon}</Text>
                  <Text style={[Typography.caption, styles.activeLabel]}>{label}</Text>
                </LinearGradient>
              ) : (
                <View style={styles.inactiveTab}>
                  <Text style={[styles.icon, styles.inactiveIcon]}>{icon}</Text>
                  <Text style={[Typography.caption, styles.inactiveLabel]}>{label}</Text>
                </View>
              )}
            </TouchableOpacity>
          );
        })}
      </LinearGradient>
    </View>
  );
};

const styles = StyleSheet.create({
  container: {
    position: 'absolute',
    bottom: 0,
    left: 0,
    right: 0,
    paddingBottom: 20,
    paddingHorizontal: 16,
  },
  bar: {
    flexDirection: 'row',
    borderRadius: 28,
    padding: 6,
    borderWidth: 1,
    borderColor: Colors.border,
    shadowColor: Colors.primary,
    shadowOffset: { width: 0, height: 4 },
    shadowOpacity: 0.3,
    shadowRadius: 16,
    elevation: 16,
  },
  tab: {
    flex: 1,
    alignItems: 'center',
  },
  activeTab: {
    paddingVertical: 8,
    paddingHorizontal: 12,
    borderRadius: 22,
    alignItems: 'center',
    width: '100%',
  },
  inactiveTab: {
    paddingVertical: 8,
    alignItems: 'center',
  },
  icon: {
    fontSize: 18,
    marginBottom: 2,
  },
  inactiveIcon: {
    opacity: 0.5,
  },
  activeLabel: {
    color: '#fff',
    fontWeight: '700',
    fontSize: 9,
    letterSpacing: 0.5,
  },
  inactiveLabel: {
    color: Colors.textMuted,
    fontSize: 9,
    letterSpacing: 0.5,
  },
});

export default CustomTabBar;
