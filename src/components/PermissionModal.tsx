import React from 'react';
import { Modal, View, Text, StyleSheet, TouchableOpacity } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { Colors } from '../assets/colors';

interface PermissionModalProps {
  visible: boolean;
  onGrant: () => void;
  onDeny: () => void;
  appName?: string;
}

export const PermissionModal: React.FC<PermissionModalProps> = ({
  visible,
  onGrant,
  onDeny,
  appName = 'Instagram Reels',
}) => {
  return (
    <Modal visible={visible} animationType="fade" transparent>
      <View style={styles.overlay}>
        <View style={styles.card}>
          <View style={styles.iconContainer}>
            <Ionicons name="shield-checkmark-outline" size={36} color={Colors.vibrantRed} />
          </View>

          <Text style={styles.title}>Tracking Permission Request</Text>
          <Text style={styles.subtitle}>
            ScrollMeter requests permission to measure physical scroll distance and reel swipes while you use <Text style={styles.highlightText}>{appName}</Text>.
          </Text>

          <View style={styles.featureBox}>
            <View style={styles.featureRow}>
              <Ionicons name="resize-outline" size={18} color={Colors.charcoal} />
              <Text style={styles.featureText}>Converts pixel drag gestures to real meters</Text>
            </View>
            <View style={styles.featureRow}>
              <Ionicons name="lock-closed-outline" size={18} color={Colors.charcoal} />
              <Text style={styles.featureText}>100% On-Device Privacy — No data leaves your phone</Text>
            </View>
          </View>

          <View style={styles.buttonRow}>
            <TouchableOpacity style={styles.denyButton} onPress={onDeny}>
              <Text style={styles.denyText}>Deny</Text>
            </TouchableOpacity>

            <TouchableOpacity style={styles.grantButton} onPress={onGrant}>
              <Text style={styles.grantText}>Allow & Open Calculator</Text>
            </TouchableOpacity>
          </View>
        </View>
      </View>
    </Modal>
  );
};

const styles = StyleSheet.create({
  overlay: {
    flex: 1,
    backgroundColor: 'rgba(23, 30, 25, 0.75)',
    justifyContent: 'center',
    alignItems: 'center',
    padding: 20,
  },
  card: {
    width: '100%',
    backgroundColor: Colors.white,
    borderRadius: 36,
    padding: 24,
    alignItems: 'center',
    borderWidth: 1,
    borderColor: Colors.cardBorder,
  },
  iconContainer: {
    width: 64,
    height: 64,
    borderRadius: 24,
    backgroundColor: 'rgba(202, 0, 19, 0.1)',
    alignItems: 'center',
    justifyContent: 'center',
    marginBottom: 16,
  },
  title: {
    fontSize: 20,
    fontWeight: '900',
    color: Colors.charcoal,
    textAlign: 'center',
  },
  subtitle: {
    fontSize: 13,
    fontWeight: '600',
    color: Colors.textSecondary,
    textAlign: 'center',
    marginTop: 8,
    lineHeight: 18,
  },
  highlightText: {
    color: Colors.vibrantRed,
    fontWeight: '800',
  },
  featureBox: {
    width: '100%',
    backgroundColor: Colors.bg,
    borderRadius: 20,
    padding: 16,
    marginVertical: 20,
    gap: 10,
  },
  featureRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
  },
  featureText: {
    fontSize: 12,
    fontWeight: '700',
    color: Colors.charcoal,
    flex: 1,
  },
  buttonRow: {
    flexDirection: 'row',
    gap: 12,
    width: '100%',
  },
  denyButton: {
    flex: 1,
    paddingVertical: 14,
    borderRadius: 20,
    backgroundColor: Colors.bg,
    alignItems: 'center',
    borderWidth: 1,
    borderColor: Colors.cardBorder,
  },
  denyText: {
    fontSize: 14,
    fontWeight: '800',
    color: Colors.charcoal,
  },
  grantButton: {
    flex: 2,
    paddingVertical: 14,
    borderRadius: 20,
    backgroundColor: Colors.vibrantRed,
    alignItems: 'center',
  },
  grantText: {
    fontSize: 13,
    fontWeight: '900',
    color: Colors.white,
  },
});
