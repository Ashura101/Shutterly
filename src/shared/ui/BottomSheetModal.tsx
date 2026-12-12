import React from 'react';
import {
  KeyboardAvoidingView,
  Modal,
  Platform,
  ScrollView,
  StyleSheet,
  Text,
  View,
  type StyleProp,
  type ViewStyle,
} from 'react-native';
import { colors, radii, spacing, typography } from '../theme/tokens';
import { CloseIcon } from './CameraIcons';
import { IconButton } from './IconButton';

export type BottomSheetModalProps = {
  visible: boolean;
  title: string;
  subtitle?: string;
  headerRight?: React.ReactNode;
  onClose: () => void;
  closeTestID?: string;
  testID?: string;
  sheetStyle?: StyleProp<ViewStyle>;
  children: React.ReactNode;
};

/**
 * Reusable dark-glass bottom-sheet modal container used for Pro formats, presets, advanced video
 * settings, diagnostics, and metadata inspection.
 */
export function BottomSheetModal({
  visible,
  title,
  subtitle,
  headerRight,
  onClose,
  closeTestID,
  testID,
  sheetStyle,
  children,
}: BottomSheetModalProps): React.JSX.Element {
  return (
    <Modal
      visible={visible}
      animationType="slide"
      transparent
      onRequestClose={onClose}>
      <KeyboardAvoidingView
        testID={testID}
        behavior={Platform.OS === 'ios' ? 'padding' : 'height'}
        style={styles.backdrop}>
        <View style={[styles.sheet, sheetStyle]}>
          <View style={styles.header}>
            <View style={styles.titleWrap}>
              <Text numberOfLines={1} style={styles.title}>
                {title}
              </Text>
              {subtitle != null && subtitle.length > 0 && (
                <Text numberOfLines={2} style={styles.subtitle}>
                  {subtitle}
                </Text>
              )}
            </View>
            <View style={styles.headerActions}>
              {headerRight}
              <IconButton
                testID={closeTestID}
                size="sm"
                accessibilityLabel={`Close ${title}`}
                icon={<CloseIcon />}
                onPress={onClose}
              />
            </View>
          </View>
          <ScrollView
            keyboardShouldPersistTaps="handled"
            contentContainerStyle={styles.scrollBody}>
            {children}
          </ScrollView>
        </View>
      </KeyboardAvoidingView>
    </Modal>
  );
}

const styles = StyleSheet.create({
  backdrop: {
    flex: 1,
    backgroundColor: colors.scrimStrong,
    justifyContent: 'flex-end',
  },
  sheet: {
    maxHeight: '88%',
    backgroundColor: colors.surface,
    borderTopLeftRadius: radii.lg,
    borderTopRightRadius: radii.lg,
    borderTopWidth: 1,
    borderColor: colors.borderSubtle,
    paddingHorizontal: spacing.lg,
    paddingTop: spacing.lg,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginBottom: spacing.md,
    gap: spacing.md,
  },
  titleWrap: {
    flex: 1,
  },
  title: {
    ...typography.title,
    color: colors.textPrimary,
  },
  subtitle: {
    ...typography.caption,
    color: colors.textSecondary,
    marginTop: 2,
  },
  headerActions: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
  },
  scrollBody: {
    gap: spacing.md,
    paddingBottom: spacing.xxl,
  },
});