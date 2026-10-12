import dayjs from 'dayjs';

/**
 * 后端时间字段统一展示格式（团队约定：yyyy-MM-dd HH:mm:ss）
 * 前端所有直接展示后端时间字段（createTime/modifyTime 等）的地方都应使用该格式，
 * 不要在页面内各自拼串或使用其它格式。
 */
export const DATE_TIME_FORMAT = 'YYYY-MM-DD HH:mm:ss';

/**
 * 提交给后端的时间字段序列化格式（ISO-8601，T 分隔）
 * @description 后端 Jackson 3 对 java.time（LocalDateTime 等）默认按 ISO-8601 反序列化，
 * 仅接受 'yyyy-MM-ddTHH:mm:ss'（或带时区），不接受展示用的空格格式（见 DATE_TIME_FORMAT）；
 * 所有以 JSON body 提交的时间字段都必须用本格式，展示仍用 DATE_TIME_FORMAT
 */
export const DATE_TIME_FORMAT_ISO = 'YYYY-MM-DDTHH:mm:ss';

/** 需保留原样展示（空）时的兜底文本 */
const EMPTY_FALLBACK = '-';

/**
 * 统一格式化后端返回的时间字段
 * @param value 后端时间值：ISO 字符串（可含 T/时区）、'yyyy-MM-dd HH:mm:ss'、
 *   时间戳（number）、Date 对象
 * @param fallback 解析失败或为空时的兜底文本，默认 '-'
 * @returns 'yyyy-MM-dd HH:mm:ss' 或兜底文本
 */
export function formatDateTime(
  value?: null | number | string | Date,
  fallback: string = EMPTY_FALLBACK,
): string {
  if (value === null || value === undefined || value === '') {
    return fallback;
  }
  // 后端可能返回不带 T 的 'yyyy-MM-dd HH:mm:ss'，转成 ISO 形式以保证各端解析一致
  const normalized =
    typeof value === 'string' ? value.replace(' ', 'T') : value;
  const date = dayjs(normalized);
  return date.isValid() ? date.format(DATE_TIME_FORMAT) : fallback;
}
