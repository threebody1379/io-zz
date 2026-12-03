import type { ReactNode } from 'react';
import { ScrollView, StyleSheet, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';

import { useResponsive } from '@/src/hooks/useResponsive';
import { useAppTheme } from '@/src/theme';

export function Screen({ children }: { children: ReactNode }) {
  const { colors, spacing } = useAppTheme();
  const { contentMaxWidth } = useResponsive();

  return (
    <SafeAreaView style={[styles.safe, { backgroundColor: colors.background }]}>
      <ScrollView contentContainerStyle={[styles.content, { padding: spacing.lg }]}>
        <View style={[styles.inner, { maxWidth: contentMaxWidth }]}>{children}</View>
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safe: { flex: 1 },
  content: { flexGrow: 1 },
  inner: { width: '100%' },
});
