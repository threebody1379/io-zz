import { useColorScheme } from 'react-native';

const palettes = {
  light: {
    primary: '#2563EB',
    background: '#F8FAFC',
    surface: '#FFFFFF',
    text: '#0F172A',
    muted: '#64748B',
    border: '#E2E8F0',
    danger: '#DC2626',
    success: '#16A34A',
  },
  dark: {
    primary: '#60A5FA',
    background: '#0F172A',
    surface: '#1E293B',
    text: '#F8FAFC',
    muted: '#94A3B8',
    border: '#334155',
    danger: '#F87171',
    success: '#4ADE80',
  },
} as const;

export const spacing = { xs: 4, sm: 8, md: 16, lg: 24, xl: 32 } as const;
export const radius = { sm: 6, md: 12, lg: 20 } as const;
export const typography = { title: 24, subtitle: 16, body: 14, caption: 12 } as const;

export function useAppTheme() {
  const scheme = useColorScheme() ?? 'light';
  return { scheme, colors: palettes[scheme], spacing, radius, typography };
}
