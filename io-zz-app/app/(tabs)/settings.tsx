import * as Updates from 'expo-updates';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { Card } from '@/src/components/Card';
import { Screen } from '@/src/components/Screen';
import { env } from '@/src/config/env';
import { useAuth } from '@/src/context/AuthContext';
import { useUpdate } from '@/src/context/UpdateContext';
import { useAppTheme } from '@/src/theme';

export default function SettingsScreen() {
  const { colors, spacing, typography } = useAppTheme();
  const { state, check, restart } = useUpdate();
  const { user, signOut } = useAuth();

  return (
    <Screen>
      <Text style={[styles.title, { color: colors.text, fontSize: typography.title }]}>设置</Text>

      <Card title="账号">
        <InfoRow label="应用编码" value={env.appCode} />
        <InfoRow label="账号" value={user?.accountName ?? '—'} />
        <InfoRow label="姓名" value={user?.nickName ?? user?.realName ?? '—'} />
        <View style={[styles.actions, { gap: spacing.sm }]}>
          <ActionButton label="退出登录" danger onPress={() => void signOut()} />
        </View>
      </Card>

      <Card title="版本与更新">
        <InfoRow label="应用版本" value={Updates.runtimeVersion ?? 'unknown'} />
        <InfoRow label="当前渠道" value={Updates.channel ?? state.channel} />
        <InfoRow label="更新状态" value={state.status} />
        <View style={[styles.actions, { gap: spacing.sm }]}>
          <ActionButton label="检查更新" onPress={() => void check()} />
          {state.status === 'available' ? <ActionButton label="重启生效" onPress={() => void restart()} /> : null}
        </View>
        <Text style={[styles.note, { color: colors.muted, fontSize: typography.caption }]}>
          原生依赖或原生配置变更时必须提升 runtimeVersion 并重新出包；普通 JS 改动走 EAS Update。
        </Text>
      </Card>

      <Card title="服务地址">
        <InfoRow label="API" value={env.apiBaseUrl} />
        <InfoRow label="更新源" value={process.env.EXPO_PUBLIC_UPDATE_URL_LABEL ?? 'EAS Update（默认）'} />
      </Card>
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

function ActionButton({ label, onPress, danger }: { danger?: boolean; label: string; onPress: () => void }) {
  const { colors, radius, spacing } = useAppTheme();
  return (
    <Pressable
      onPress={onPress}
      style={({ pressed }) => [
        styles.button,
        {
          backgroundColor: danger ? colors.danger : colors.primary,
          borderRadius: radius.sm,
          paddingVertical: spacing.sm,
          opacity: pressed ? 0.6 : 1,
        },
      ]}>
      <Text style={[styles.buttonText, { color: colors.surface }]}>{label}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  title: { fontWeight: '700', marginBottom: 20 },
  row: { flexDirection: 'row', justifyContent: 'space-between', paddingVertical: 4 },
  rowLabel: { marginRight: 12 },
  rowValue: { flexShrink: 1, textAlign: 'right' },
  actions: { flexDirection: 'row', marginTop: 12 },
  button: { paddingHorizontal: 16 },
  buttonText: { fontWeight: '600' },
  note: { marginTop: 12, lineHeight: 18 },
});
