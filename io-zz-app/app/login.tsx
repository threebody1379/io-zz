import { Redirect } from 'expo-router';
import { useEffect, useState } from 'react';
import {
  ActivityIndicator,
  Alert,
  Modal,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  View,
} from 'react-native';

import { Screen } from '@/src/components/Screen';
import { useAuth } from '@/src/context/AuthContext';
import { getPublishedAgreements, type Agreement } from '@/src/services/agreement';
import { sendEmailCaptcha, sendPhoneCaptcha } from '@/src/services/auth';
import { useAppTheme } from '@/src/theme';

type LoginMode = 'email' | 'password' | 'phone';

const tabs: { label: string; value: LoginMode }[] = [
  { label: '账号登录', value: 'password' },
  { label: '手机号登录', value: 'phone' },
  { label: '邮箱登录', value: 'email' },
];

function stripHtml(content?: string) {
  return (content ?? '').replace(/<[^>]*>/g, ' ').replace(/&nbsp;/g, ' ').replace(/\s+/g, ' ').trim();
}

export default function LoginScreen() {
  const { colors, spacing, radius, typography } = useAppTheme();
  const {
    status,
    loginLoading,
    signInWithEmail,
    signInWithPassword,
    signInWithPhone,
  } = useAuth();

  const [mode, setMode] = useState<LoginMode>('password');
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [phone, setPhone] = useState('');
  const [email, setEmail] = useState('');
  const [code, setCode] = useState('');
  const [countdown, setCountdown] = useState(0);
  const [agreements, setAgreements] = useState<Agreement[]>([]);
  const [agreementsLoading, setAgreementsLoading] = useState(true);
  const [agreed, setAgreed] = useState(false);
  const [preview, setPreview] = useState<Agreement | null>(null);

  useEffect(() => {
    let mounted = true;
    void getPublishedAgreements('LOGIN')
      .then((list) => {
        if (mounted) setAgreements(list ?? []);
      })
      .catch(() => {
        if (mounted) setAgreements([]);
      })
      .finally(() => {
        if (mounted) setAgreementsLoading(false);
      });
    return () => {
      mounted = false;
    };
  }, []);

  const counting = countdown > 0;
  useEffect(() => {
    if (!counting) return;
    const timer = setInterval(() => setCountdown((value) => Math.max(0, value - 1)), 1000);
    return () => clearInterval(timer);
  }, [counting]);

  if (status === 'loading') {
    return null;
  }
  if (status === 'authenticated') {
    return <Redirect href="/" />;
  }

  const canSubmit = !agreementsLoading && (agreements.length === 0 || agreed);

  async function submit() {
    if (!canSubmit) {
      Alert.alert('提示', '请先阅读并勾选同意协议');
      return;
    }
    try {
      if (mode === 'password') {
        await signInWithPassword(username.trim(), password);
      } else if (mode === 'phone') {
        await signInWithPhone(phone.trim(), code.trim());
      } else {
        await signInWithEmail(email.trim(), code.trim());
      }
    } catch (error) {
      Alert.alert('登录失败', error instanceof Error ? error.message : '请稍后重试');
    }
  }

  async function sendCode() {
    try {
      if (mode === 'phone') {
        if (!/^\d{11}$/.test(phone.trim())) {
          Alert.alert('提示', '请输入 11 位手机号');
          return;
        }
        await sendPhoneCaptcha(phone.trim());
      } else {
        if (!email.includes('@')) {
          Alert.alert('提示', '请输入有效邮箱');
          return;
        }
        await sendEmailCaptcha(email.trim());
      }
      setCountdown(60);
    } catch (error) {
      Alert.alert('发送失败', error instanceof Error ? error.message : '请稍后重试');
    }
  }

  return (
    <Screen>
      <View style={[styles.header, { marginTop: spacing.xl }]}>
        <Text style={[styles.title, { color: colors.text, fontSize: typography.title }]}>内部运营平台</Text>
        <Text style={[styles.subtitle, { color: colors.muted, fontSize: typography.body }]}>
          请使用企业账号登录
        </Text>
      </View>

      <View style={[styles.tabs, { gap: spacing.lg, borderBottomColor: colors.border }]}>
        {tabs.map((item) => (
          <Pressable key={item.value} onPress={() => setMode(item.value)}>
            <Text
              style={[
                styles.tab,
                {
                  color: mode === item.value ? colors.primary : colors.muted,
                  borderBottomColor: mode === item.value ? colors.primary : 'transparent',
                  fontSize: typography.body,
                },
              ]}>
              {item.label}
            </Text>
          </Pressable>
        ))}
      </View>

      {mode === 'password' ? (
        <View style={styles.form}>
          <Field label="账号" value={username} onChangeText={setUsername} placeholder="用户名" colors={colors} radius={radius} spacing={spacing} />
          <Field label="密码" value={password} onChangeText={setPassword} placeholder="密码" secureTextEntry colors={colors} radius={radius} spacing={spacing} />
        </View>
      ) : null}

      {mode === 'phone' ? (
        <View style={styles.form}>
          <Field label="手机号" value={phone} onChangeText={setPhone} placeholder="手机号" keyboardType="phone-pad" colors={colors} radius={radius} spacing={spacing} />
          <View style={styles.codeRow}>
            <View style={styles.codeInput}>
              <Field label="验证码" value={code} onChangeText={setCode} placeholder="短信验证码" keyboardType="number-pad" colors={colors} radius={radius} spacing={spacing} />
            </View>
            <Pressable
              onPress={() => void sendCode()}
              disabled={counting}
              style={({ pressed }) => [
                styles.codeButton,
                { borderColor: colors.primary, borderRadius: radius.sm, opacity: counting || pressed ? 0.5 : 1 },
              ]}>
              <Text style={{ color: colors.primary }}>{counting ? `${countdown}s` : '获取验证码'}</Text>
            </Pressable>
          </View>
        </View>
      ) : null}

      {mode === 'email' ? (
        <View style={styles.form}>
          <Field label="邮箱" value={email} onChangeText={setEmail} placeholder="企业邮箱" keyboardType="email-address" autoCapitalize="none" colors={colors} radius={radius} spacing={spacing} />
          <View style={styles.codeRow}>
            <View style={styles.codeInput}>
              <Field label="验证码" value={code} onChangeText={setCode} placeholder="邮箱验证码" keyboardType="number-pad" colors={colors} radius={radius} spacing={spacing} />
            </View>
            <Pressable
              onPress={() => void sendCode()}
              disabled={counting}
              style={({ pressed }) => [
                styles.codeButton,
                { borderColor: colors.primary, borderRadius: radius.sm, opacity: counting || pressed ? 0.5 : 1 },
              ]}>
              <Text style={{ color: colors.primary }}>{counting ? `${countdown}s` : '获取验证码'}</Text>
            </Pressable>
          </View>
        </View>
      ) : null}

      {agreementsLoading ? (
        <Text style={[styles.agreementHint, { color: colors.muted }]}>协议加载中…</Text>
      ) : agreements.length > 0 ? (
        <View style={styles.agreementRow}>
          <Pressable onPress={() => setAgreed((value) => !value)} style={styles.checkbox}>
            <View
              style={[
                styles.checkboxBox,
                { borderColor: agreed ? colors.primary : colors.border, backgroundColor: agreed ? colors.primary : 'transparent' },
              ]}>
              {agreed ? <Text style={{ color: colors.surface, fontSize: 11 }}>✓</Text> : null}
            </View>
            <Text style={{ color: colors.muted }}>我已阅读并同意</Text>
          </Pressable>
          {agreements.map((item) => (
            <Pressable key={item.id} onPress={() => setPreview(item)}>
              <Text style={{ color: colors.primary }}>《{item.name}》</Text>
            </Pressable>
          ))}
        </View>
      ) : null}

      <Pressable
        onPress={() => void submit()}
        disabled={loginLoading || !canSubmit}
        style={({ pressed }) => [
          styles.submit,
          {
            backgroundColor: colors.primary,
            borderRadius: radius.md,
            opacity: loginLoading || !canSubmit || pressed ? 0.6 : 1,
          },
        ]}>
        {loginLoading ? (
          <ActivityIndicator color={colors.surface} />
        ) : (
          <Text style={[styles.submitText, { color: colors.surface, fontSize: typography.subtitle }]}>登录</Text>
        )}
      </Pressable>

      <Modal visible={preview !== null} animationType="fade" transparent onRequestClose={() => setPreview(null)}>
        <View style={styles.modalBackdrop}>
          <View style={[styles.modalCard, { backgroundColor: colors.surface, borderRadius: radius.lg }]}>
            <Text style={[styles.modalTitle, { color: colors.text }]}>{preview?.name}</Text>
            <ScrollView style={styles.modalBody}>
              <Text style={{ color: colors.text, lineHeight: 20 }}>{stripHtml(preview?.content)}</Text>
            </ScrollView>
            <Pressable onPress={() => setPreview(null)} style={styles.modalClose}>
              <Text style={{ color: colors.primary }}>关闭</Text>
            </Pressable>
          </View>
        </View>
      </Modal>
    </Screen>
  );
}

function Field({
  label,
  value,
  onChangeText,
  placeholder,
  secureTextEntry,
  keyboardType,
  autoCapitalize,
  colors,
  radius,
  spacing,
}: {
  label: string;
  value: string;
  onChangeText: (value: string) => void;
  placeholder: string;
  secureTextEntry?: boolean;
  keyboardType?: 'default' | 'email-address' | 'number-pad' | 'phone-pad';
  autoCapitalize?: 'none' | 'sentences';
  colors: ReturnType<typeof useAppTheme>['colors'];
  radius: ReturnType<typeof useAppTheme>['radius'];
  spacing: ReturnType<typeof useAppTheme>['spacing'];
}) {
  return (
    <View style={styles.field}>
      <Text style={[styles.fieldLabel, { color: colors.muted }]}>{label}</Text>
      <TextInput
        value={value}
        onChangeText={onChangeText}
        placeholder={placeholder}
        placeholderTextColor={colors.muted}
        secureTextEntry={secureTextEntry}
        keyboardType={keyboardType}
        autoCapitalize={autoCapitalize}
        style={[
          styles.input,
          { borderColor: colors.border, borderRadius: radius.sm, color: colors.text, padding: spacing.sm },
        ]}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  header: { alignItems: 'center' },
  title: { fontWeight: '700' },
  subtitle: { marginTop: 6 },
  tabs: { flexDirection: 'row', marginTop: 32, borderBottomWidth: 1 },
  tab: { paddingBottom: 10, borderBottomWidth: 2 },
  form: { marginTop: 24, gap: 16 },
  field: { gap: 6 },
  fieldLabel: { fontSize: 12 },
  input: { borderWidth: 1 },
  codeRow: { flexDirection: 'row', alignItems: 'flex-end', gap: 12 },
  codeInput: { flex: 1 },
  codeButton: { borderWidth: 1, paddingVertical: 14, paddingHorizontal: 12 },
  agreementRow: { flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', marginTop: 20, gap: 4 },
  agreementHint: { marginTop: 20 },
  checkbox: { flexDirection: 'row', alignItems: 'center', gap: 6 },
  checkboxBox: { width: 16, height: 16, borderWidth: 1, alignItems: 'center', justifyContent: 'center' },
  submit: { marginTop: 28, paddingVertical: 14, alignItems: 'center' },
  submitText: { fontWeight: '600' },
  modalBackdrop: { flex: 1, backgroundColor: '#00000080', alignItems: 'center', justifyContent: 'center', padding: 24 },
  modalCard: { width: '100%', maxHeight: '80%', padding: 20 },
  modalTitle: { fontSize: 16, fontWeight: '600', marginBottom: 12 },
  modalBody: { maxHeight: 360 },
  modalClose: { alignSelf: 'flex-end', marginTop: 16 },
});
