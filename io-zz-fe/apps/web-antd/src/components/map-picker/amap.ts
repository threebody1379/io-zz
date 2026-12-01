/** 高德 JS API 2.0 运行时加载器：MapPicker / MapViewer 共用同一份脚本缓存 */

const AMAP_KEY = (import.meta.env.VITE_GLOB_AMAP_KEY ?? '').trim();
const AMAP_SECURITY_CODE = (import.meta.env.VITE_GLOB_AMAP_SECURITY_CODE ?? '').trim();

/** 是否配置了 Web 端 JS API Key；未配置时组件降级为文本展示 */
export const hasAmapKey = !!AMAP_KEY;

let loader: null | Promise<unknown> = null;

export function loadAMap(): Promise<unknown> {
  if (loader) {
    return loader;
  }
  loader = new Promise<unknown>((resolve, reject) => {
    const existed = (window as unknown as { AMap?: unknown }).AMap;
    if (existed) {
      resolve(existed);
      return;
    }
    // 安全密钥必须在 maps 脚本加载前挂到 window 上，否则 JS API 无法通过校验
    if (AMAP_SECURITY_CODE) {
      (
        window as unknown as {
          _AMapSecurityConfig?: { securityJsCode: string };
        }
      )._AMapSecurityConfig = { securityJsCode: AMAP_SECURITY_CODE };
    }
    const script = document.createElement('script');
    script.async = true;
    script.src = `https://webapi.amap.com/maps?v=2.0&key=${AMAP_KEY}&plugin=AMap.Geocoder,AMap.PlaceSearch,AMap.DistrictSearch`;
    script.addEventListener('load', () => {
      const amapNs = (window as unknown as { AMap?: unknown }).AMap;
      if (amapNs) {
        resolve(amapNs);
      } else {
        reject(new Error('高德地图初始化失败'));
      }
    });
    script.addEventListener('error', () => {
      reject(new Error('高德地图脚本加载失败，请检查网络或 Key 配置'));
    });
    document.head.append(script);
  }).catch((error: unknown) => {
    // 失败后允许下次重试
    loader = null;
    throw error;
  });
  return loader;
}
