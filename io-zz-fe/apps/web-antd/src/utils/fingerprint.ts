/**
 * 设备指纹（登录/刷新令牌请求携带，供服务端做设备维度识别）
 * @description 轻量自研指纹，不依赖三方 SDK：
 * - 基础信号：userAgent / 语言 / 平台 / CPU 核数 / 内存 / 屏幕与色深 / 像素比 / 时区 / 触控点数
 * - Canvas 信号：同文本图形渲染结果（隐私模式或禁用 canvas 时为空，指纹退化为仅基础信号）
 * - 两段信号分别做 FNV-1a 32 位哈希后拼接，进程内只计算一次并缓存
 * @note 指纹用于设备识别而非安全凭据：浏览器升级、分辨率变化、隐私模式会导致取值变化；
 *   需要强指纹（跨浏览器稳定识别）时应接入专业 SDK 或由服务端结合 IP/UA 综合判定
 */

/** 指纹缓存（进程内只计算一次） */
let cachedFingerprint: null | string = null;

/**
 * FNV-1a 32 位哈希（十六进制，固定 8 位）
 * @param input 待哈希字符串
 */
function hash32(input: string): string {
  let hash = 0x811c_9dc5;
  for (let i = 0; i < input.length; i++) {
    hash ^= input.charCodeAt(i);
    // Math.imul 保证按 32 位整数乘法，避免精度溢出
    hash = Math.imul(hash, 0x0100_0193) >>> 0;
  }
  return hash.toString(16).padStart(8, '0');
}

/** Canvas 渲染指纹：隐私模式/禁用 canvas 时返回空字符串 */
function canvasSignal(): string {
  try {
    const canvas = document.createElement('canvas');
    const ctx = canvas.getContext('2d');
    if (!ctx) {
      return '';
    }
    ctx.textBaseline = 'top';
    ctx.font = '14px "Arial"';
    ctx.fillStyle = '#f60';
    ctx.fillRect(0, 0, 80, 20);
    ctx.fillStyle = '#069';
    ctx.fillText('io-zz-fe', 2, 15);
    return canvas.toDataURL();
  } catch {
    return '';
  }
}

/** 基础环境信号（不含 canvas） */
function baseSignal(): string {
  const nav = window.navigator;
  const screen = window.screen;
  const navExtra = nav as Navigator & { deviceMemory?: number };
  return [
    nav.userAgent,
    nav.language,
    (nav.languages ?? []).join(','),
    nav.platform,
    String(nav.hardwareConcurrency ?? ''),
    String(navExtra.deviceMemory ?? ''),
    `${screen.width}x${screen.height}x${screen.colorDepth}`,
    String(window.devicePixelRatio ?? ''),
    Intl.DateTimeFormat().resolvedOptions().timeZone ?? '',
    String(nav.maxTouchPoints ?? ''),
  ].join('|');
}

/**
 * 设备指纹（同步，进程内缓存）
 * @returns 指纹字符串（16 位十六进制；canvas 不可用时为 8 位），非浏览器环境返回空字符串
 */
export function getDeviceFingerprint(): string {
  if (cachedFingerprint !== null) {
    return cachedFingerprint;
  }
  if (typeof window === 'undefined') {
    cachedFingerprint = '';
    return cachedFingerprint;
  }
  const canvas = canvasSignal();
  cachedFingerprint = `${hash32(baseSignal())}${canvas ? hash32(canvas) : ''}`;
  return cachedFingerprint;
}
