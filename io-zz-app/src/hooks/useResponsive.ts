import { useWindowDimensions } from 'react-native';

export type Breakpoint = 'compact' | 'expanded';

export function useResponsive() {
  const { width, height, scale, fontScale } = useWindowDimensions();
  const breakpoint: Breakpoint = width >= 600 ? 'expanded' : 'compact';
  const isTablet = breakpoint === 'expanded';

  return {
    width,
    height,
    scale,
    fontScale,
    breakpoint,
    isTablet,
    columns: isTablet ? 2 : 1,
    contentMaxWidth: isTablet ? 960 : width,
  };
}
