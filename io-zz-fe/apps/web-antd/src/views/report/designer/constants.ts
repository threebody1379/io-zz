/**
 * 报表设计器公共字典与工具（列表设计器与大数据屏设计器共用）
 * @description 下拉项与后端 ReportDsl 的枚举一一对应，两个设计器共用一份，避免枚举漂移。
 */
import type {
  ReportFieldAgg,
  ReportFieldFn,
  ReportFilterOp,
  ReportJoinType,
  ReportLogic,
  ReportMode,
  ReportOrderDirection,
} from '#/api';

/** 报表模式文案 */
export const MODE_TEXT: Record<ReportMode, string> = {
  LIST: '列表',
  SCREEN: '大屏',
};

/** 字段函数下拉：与后端 Fn 白名单一致，按用途分组 */
export const FN_OPTIONS: {
  label: string;
  options: { label: string; value: ReportFieldFn }[];
}[] = [
  {
    label: '日期时间',
    options: [
      { label: '取日期 DATE', value: 'DATE' },
      { label: '年 YEAR', value: 'YEAR' },
      { label: '月 MONTH', value: 'MONTH' },
      { label: '日 DAY', value: 'DAY' },
      { label: '时 HOUR', value: 'HOUR' },
      { label: '分 MINUTE', value: 'MINUTE' },
      { label: '秒 SECOND', value: 'SECOND' },
      { label: '星期 WEEKDAY', value: 'WEEKDAY' },
    ],
  },
  {
    label: '字符串',
    options: [
      { label: '转大写 UPPER', value: 'UPPER' },
      { label: '转小写 LOWER', value: 'LOWER' },
      { label: '去空格 TRIM', value: 'TRIM' },
      { label: '长度 LENGTH', value: 'LENGTH' },
    ],
  },
  {
    label: '数值',
    options: [
      { label: '绝对值 ABS', value: 'ABS' },
      { label: '四舍五入 ROUND', value: 'ROUND' },
      { label: '向上取整 CEIL', value: 'CEIL' },
      { label: '向下取整 FLOOR', value: 'FLOOR' },
    ],
  },
];

/** 条件组逻辑连接词 */
export const LOGIC_OPTIONS: { label: string; value: ReportLogic }[] = [
  { label: '且 AND', value: 'AND' },
  { label: '或 OR', value: 'OR' },
];

/** 过滤操作符 */
export const OP_OPTIONS: { label: string; value: ReportFilterOp }[] = [
  { label: '等于', value: 'EQ' },
  { label: '不等于', value: 'NE' },
  { label: '大于', value: 'GT' },
  { label: '大于等于', value: 'GE' },
  { label: '小于', value: 'LT' },
  { label: '小于等于', value: 'LE' },
  { label: '包含', value: 'LIKE' },
  { label: '不包含', value: 'NOT_LIKE' },
  { label: '属于（逗号分隔）', value: 'IN' },
  { label: '不属于（逗号分隔）', value: 'NOT_IN' },
  { label: '区间（起始,结束）', value: 'BETWEEN' },
  { label: '为空', value: 'IS_NULL' },
  { label: '不为空', value: 'IS_NOT_NULL' },
];

/** 无需输入值的操作符 */
export const VALUE_LESS_OPS: ReportFilterOp[] = ['IS_NULL', 'IS_NOT_NULL'];

/** 排序方向 */
export const DIRECTION_OPTIONS: {
  label: string;
  value: ReportOrderDirection;
}[] = [
  { label: '升序', value: 'ASC' },
  { label: '倒序', value: 'DESC' },
];

/** 字段聚合方式 */
export const AGG_OPTIONS: { label: string; value: ReportFieldAgg }[] = [
  { label: '不聚合', value: 'NONE' },
  { label: '求和', value: 'SUM' },
  { label: '计数', value: 'COUNT' },
  { label: '去重计数', value: 'COUNT_DISTINCT' },
  { label: '平均值', value: 'AVG' },
  { label: '最大值', value: 'MAX' },
  { label: '最小值', value: 'MIN' },
];

/** 关联类型 */
export const JOIN_TYPE_OPTIONS: { label: string; value: ReportJoinType }[] = [
  { label: 'INNER JOIN', value: 'INNER' },
  { label: 'LEFT JOIN', value: 'LEFT' },
  { label: 'RIGHT JOIN', value: 'RIGHT' },
];

/**
 * 输出列名：表别名点号换下划线，带函数时追加函数后缀。
 * 与后端 Field.alias 约定一致（带点引用默认取最后一段，函数前缀小写）。
 */
export function outputAliasOf(column: string, fn?: ReportFieldFn) {
  return `${column.replace(/\./g, '_')}${fn ? `_${fn.toLowerCase()}` : ''}`;
}

/** 按英文逗号拆分多值（IN / BETWEEN） */
export function splitValues(raw: string) {
  return raw
    .split(',')
    .map((item) => item.trim())
    .filter(Boolean);
}

/** 过滤值输入提示按操作符区分 */
export function filterValuePlaceholder(op: ReportFilterOp) {
  if (op === 'BETWEEN') {
    return '起始值, 结束值（英文逗号分隔）';
  }
  if (op === 'IN' || op === 'NOT_IN') {
    return '多个值用英文逗号分隔';
  }
  return '输入值';
}
