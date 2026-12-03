import { Pressable, StyleSheet, Text, View } from 'react-native';

import { Card } from '@/src/components/Card';
import { Screen } from '@/src/components/Screen';
import { env } from '@/src/config/env';
import { useUpdate } from '@/src/context/UpdateContext';
import { useResponsive } from '@/src/hooks/useResponsive';
import { getDeviceInfo } from '@/src/services/native';
import type { UpdateStatus } from '@/src/services/update';
import { useAppTheme } from '@/src/theme';

const statusLabels: Record<UpdateStatus, string> = {
  idle: '未检查',
  checking: '检查中',
  downloading: '下载中',
  available: '可重启生效',
  'up-to-date': '已是最新',
  restarting: '重启中',
  error: '检查失败',
};

export default function HomeScreen() {
  const { colors, spacing, typography } = useAppTheme();
  const { isTablet } = useResponsive();
  const { state, check, restart } = useUpdate();
  const device = getDeviceInfo();

  return (
    <Screen>
      <Text style={[styles.title, { color: colors.text, fontSize: typography.title }]}>内部应用工作台</Text>
      <Text style={[styles.subtitle, { color: colors.muted, fontSize: typography.body }]}>
        一套代码适配 Android / iOS 手机与平板
      </Text>

      <View style={[styles.grid, { flexDirection: isTablet ? 'row' : 'column', gap: spacing.md }]}>
        <View style={styles.gridItem}>
          <Card title="运行状态">
            <InfoRow label="设备形态" value={device.formFactor} />
            <InfoRow label="设备型号" value={`${device.brand} ${device.model}`} />
            <InfoRow label="系统版本" value={device.os} />
            <InfoRow label="API 地址" value={env.apiBaseUrl} />
          </Card>
        </View>

        <View style={styles.gridItem}>
          <Card title="热更新">
            <InfoRow label="渠道" value={state.channel} />
            <InfoRow label="状态" value={statusLabels[state.status]} />
            {state.message ? <InfoRow label="说明" value={state.message} /> : null}
            <View style={[styles.actions, { gap: spacing.sm }]}>
              <ActionButton label="检查更新" onPress={() => void check()} disabled={state.status === 'checking' || state.status === 'downloading'} />
              {state.status === 'available' && !state.mandatory ? (
                <ActionButton label="重启生效" onPress={() => void restart()} />
              ) : null}
            </View>
          </Card>
        </View>
      </View>
    </Screen>
  );
}

function InfoRow({ label, value }: { label: string; value: string }) {
  const { colors, typography } = useAppTheme();
  return (
    <View style={styles.row}>
      <Text style={[styles.rowLabel, { color: colors.muted, fontSize: typography.caption }]}>{label}</Text>
      <Text style={[styles.rowValue, { color: colors.text, fontSize: typography.body }]}>{value}</Text>
    </View>
  );
}

function ActionButton({ label, onPress, disabled }: { label: string; onPress: () => void; disabled?: boolean }) {
  const { colors, radius, spacing } = useAppTheme();
  return (
    <Pressable
      onPress={onPress}
      disabled={disabled}
      style={({ pressed }) => [
        styles.button,
        { backgroundColor: colors.primary, borderRadius: radius.sm, paddingVertical: spacing.sm, opacity: disabled || pressed ? 0.6 : 1 },
      ]}>
      <Text style={[styles.buttonText, { color: colors.surface }]}>{label}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  title: { fontWeight: '700' },
  subtitle: { marginTop: 6 },
  grid: { marginTop: 20 },
  gridItem: { flex: 1 },
  row: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', paddingVertical: 4 },
  rowLabel: { flexShrink: 0, marginRight: 12 },
  rowValue: { flexShrink: 1, textAlign: 'right' },
  actions: { flexDirection: 'row', marginTop: 12 },
  button: { paddingHorizontal: 16 },
  buttonText: { fontWeight: '600' },
});
