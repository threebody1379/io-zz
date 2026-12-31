import { Redirect, Tabs } from 'expo-router';
import { SymbolView } from 'expo-symbols';

import { useAuth } from '@/src/context/AuthContext';
import { useAppTheme } from '@/src/theme';

export default function TabLayout() {
  const { colors } = useAppTheme();
  const { status } = useAuth();

  if (status === 'loading') {
    return null;
  }
  if (status === 'guest') {
    return <Redirect href="/login" />;
  }

  return (
    <Tabs
      screenOptions={{
        tabBarActiveTintColor: colors.primary,
        headerStyle: { backgroundColor: colors.surface },
        headerTintColor: colors.text,
      }}>
      <Tabs.Screen
        name="index"
        options={{
          title: '概览',
          headerTitle: 'io-zz 内部应用',
          tabBarIcon: ({ color, size }) => (
            <SymbolView name={{ ios: 'house.fill', android: 'home', web: 'home' }} tintColor={color} size={size} />
          ),
        }}
      />
      <Tabs.Screen
        name="native"
        options={{
          title: '原生能力',
          tabBarIcon: ({ color, size }) => (
            <SymbolView name={{ ios: 'camera.fill', android: 'photo_camera', web: 'photo_camera' }} tintColor={color} size={size} />
          ),
        }}
      />
      <Tabs.Screen
        name="settings"
        options={{
          title: '设置',
          tabBarIcon: ({ color, size }) => (
            <SymbolView name={{ ios: 'gearshape.fill', android: 'settings', web: 'settings' }} tintColor={color} size={size} />
          ),
        }}
      />
    </Tabs>
  );
}
