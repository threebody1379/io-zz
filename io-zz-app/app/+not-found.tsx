import { Link, Stack } from 'expo-router';
import { StyleSheet, Text, View } from 'react-native';

import { Screen } from '@/src/components/Screen';
import { useAppTheme } from '@/src/theme';

export default function NotFoundScreen() {
  const { colors, typography } = useAppTheme();

  return (
    <>
      <Stack.Screen options={{ title: '页面不存在' }} />
      <Screen>
        <View style={styles.container}>
          <Text style={[styles.title, { color: colors.text, fontSize: typography.title }]}>页面不存在</Text>
          <Link href="/" style={styles.link}>
            <Text style={{ color: colors.primary }}>返回首页</Text>
          </Link>
        </View>
      </Screen>
    </>
  );
}

const styles = StyleSheet.create({
  container: { alignItems: 'center', paddingTop: 80 },
  title: { fontWeight: '700' },
  link: { marginTop: 16 },
});
