import type { ReactNode } from 'react';
import { StyleSheet, Text, View } from 'react-native';

import { useAppTheme } from '@/src/theme';

export function Card({ title, children }: { title?: string; children: ReactNode }) {
  const { colors, radius, spacing, typography } = useAppTheme();

  return (
    <View
      style={[
        styles.card,
        { backgroundColor: colors.surface, borderColor: colors.border, borderRadius: radius.md, padding: spacing.md },
      ]}>
      {title ? <Text style={[styles.title, { color: colors.text, fontSize: typography.subtitle }]}>{title}</Text> : null}
      {children}
    </View>
  );
}

const styles = StyleSheet.create({
  card: { borderWidth: 1, gap: 8 },
  title: { fontWeight: '600' },
});
