import { useState } from 'react';
import { Image, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';

import { Card } from '@/src/components/Card';
import { Screen } from '@/src/components/Screen';
import { pickImage, tokenStorage } from '@/src/services/native';
import { useAppTheme } from '@/src/theme';

export default function NativeScreen() {
  const { colors, spacing, radius, typography } = useAppTheme();
  const [imageUri, setImageUri] = useState<string | null>(null);
  const [token, setToken] = useState('');
  const [storedToken, setStoredToken] = useState<string | null>(null);
  const [message, setMessage] = useState('');

  return (
    <Screen>
      <Text style={[styles.title, { color: colors.text, fontSize: typography.title }]}>原生能力</Text>
      <Text style={[styles.subtitle, { color: colors.muted, fontSize: typography.body }]}>
        页面只访问 src/services/native 适配层，不直接依赖 expo-* 模块
      </Text>

      <Card title="相机与相册">
        <View style={[styles.actions, { gap: spacing.sm }]}>
          <ActionButton label="拍照" onPress={() => void takePhoto(setImageUri, setMessage)} />
          <ActionButton label="从相册选择" onPress={() => void chooseFromLibrary(setImageUri, setMessage)} />
        </View>
        {imageUri ? <Image source={{ uri: imageUri }} style={[styles.preview, { borderRadius: radius.md }]} /> : null}
        {message ? <Text style={[styles.message, { color: colors.muted }]}>{message}</Text> : null}
      </Card>

      <Card title="安全存储">
        <TextInput
          value={token}
          onChangeText={setToken}
          placeholder="输入演示 Token"
          placeholderTextColor={colors.muted}
          autoCapitalize="none"
          style={[styles.input, { borderColor: colors.border, color: colors.text, borderRadius: radius.sm, padding: spacing.sm }]}
        />
        <View style={[styles.actions, { gap: spacing.sm }]}>
          <ActionButton label="保存" onPress={() => void saveToken(token)} />
          <ActionButton label="读取" onPress={() => void readToken(setStoredToken)} />
          <ActionButton label="删除" onPress={() => void removeToken(setStoredToken)} />
        </View>
        <Text style={[styles.stored, { color: colors.muted }]}>已存储：{storedToken ?? '无'}</Text>
      </Card>
    </Screen>
  );
}

async function takePhoto(setUri: (uri: string | null) => void, setMessage: (message: string) => void) {
  const uri = await pickImage('camera');
  setUri(uri);
  setMessage(uri ? '已通过系统相机获取图片' : '未获得相机权限或已取消');
}

async function chooseFromLibrary(setUri: (uri: string | null) => void, setMessage: (message: string) => void) {
  const uri = await pickImage('library');
  setUri(uri);
  setMessage(uri ? '已从相册获取图片' : '未获得相册权限或已取消');
}

async function saveToken(token: string) {
  if (token) {
    await tokenStorage.set(token);
  }
}

async function readToken(setStoredToken: (token: string | null) => void) {
  setStoredToken(await tokenStorage.get());
}

async function removeToken(setStoredToken: (token: string | null) => void) {
  await tokenStorage.remove();
  setStoredToken(null);
}

function ActionButton({ label, onPress }: { label: string; onPress: () => void }) {
  const { colors, radius, spacing } = useAppTheme();
  return (
    <Pressable
      onPress={onPress}
      style={({ pressed }) => [
        styles.button,
        { backgroundColor: colors.primary, borderRadius: radius.sm, paddingVertical: spacing.sm, opacity: pressed ? 0.6 : 1 },
      ]}>
      <Text style={[styles.buttonText, { color: colors.surface }]}>{label}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  title: { fontWeight: '700' },
  subtitle: { marginTop: 6, marginBottom: 20 },
  actions: { flexDirection: 'row', flexWrap: 'wrap', marginTop: 12 },
  button: { paddingHorizontal: 14 },
  buttonText: { fontWeight: '600' },
  preview: { width: '100%', height: 220, marginTop: 16, backgroundColor: '#00000010' },
  message: { marginTop: 8 },
  input: { borderWidth: 1 },
  stored: { marginTop: 12 },
});
