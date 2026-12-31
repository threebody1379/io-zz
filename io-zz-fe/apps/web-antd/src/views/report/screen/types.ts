/**
 * 大屏设计器（GoView 风格）前端模型
 * @description 画布配置存于 report_def.view_config：
 * components 通过 datasetId 引用 report_dataset（可复用），后端只解析 datasetId 做权限校验，
 * 其余布局/样式原样透传。图表数据一律由数据集 DSL 翻译成 SPL 查询，前端不做 SQL 拼接。
 */
import type {
  ReportDatasetDTO,
  ReportDsl,
  ReportDslField,
  ReportScreenComponent,
  ReportScreenComponentType,
  ReportScreenConfig,
} from '#/api';

/** 数据集行数据：key 为 DSL 输出别名 */
export type ScreenRows = Record<string, unknown>[];

/** 组件库分组 */
export const SCREEN_PALETTE_GROUPS = ['基础图表', '高级图表', '信息'] as const;

/** 走 ECharts 渲染的组件类型（指标卡 / 明细表 / 文本仍是 HTML 组件） */
export const SCREEN_CHART_TYPES: ReportScreenComponentType[] = [
  'bar',
  'custom',
  'funnel',
  'gauge',
  'heatmap',
  'line',
  'pie',
  'radar',
  'ring',
  'scatter',
];

/** 是否 ECharts 图表组件 */
export function isChartType(type: ReportScreenComponentType) {
  return SCREEN_CHART_TYPES.includes(type);
}

/** 组件库条目 */
export interface ScreenPaletteItem {
  type: ReportScreenComponentType;
  name: string;
  icon: string;
  group: (typeof SCREEN_PALETTE_GROUPS)[number];
  /** 拖入画布时的默认尺寸 */
  w: number;
  h: number;
  /** 默认标题 */
  title: string;
}

/** 组件库：拖拽/点击添加到画布 */
export const SCREEN_PALETTE: ScreenPaletteItem[] = [
  {
    type: 'stat',
    name: '指标卡',
    icon: 'lucide:hash',
    group: '信息',
    w: 360,
    h: 180,
    title: '核心指标',
  },
  {
    type: 'bar',
    name: '柱状图',
    icon: 'lucide:chart-column',
    group: '基础图表',
    w: 560,
    h: 340,
    title: '柱状图',
  },
  {
    type: 'line',
    name: '折线图',
    icon: 'lucide:chart-line',
    group: '基础图表',
    w: 560,
    h: 340,
    title: '趋势图',
  },
  {
    type: 'pie',
    name: '饼图',
    icon: 'lucide:chart-pie',
    group: '基础图表',
    w: 420,
    h: 340,
    title: '占比分布',
  },
  {
    type: 'ring',
    name: '环形图',
    icon: 'lucide:circle-dot',
    group: '基础图表',
    w: 420,
    h: 340,
    title: '占比分布',
  },
  {
    type: 'gauge',
    name: '仪表盘',
    icon: 'lucide:gauge',
    group: '高级图表',
    w: 360,
    h: 340,
    title: '完成率',
  },
  {
    type: 'radar',
    name: '雷达图',
    icon: 'lucide:radar',
    group: '高级图表',
    w: 420,
    h: 360,
    title: '多维对比',
  },
  {
    type: 'scatter',
    name: '散点图',
    icon: 'lucide:scatter-chart',
    group: '高级图表',
    w: 560,
    h: 340,
    title: '相关性分析',
  },
  {
    type: 'funnel',
    name: '漏斗图',
    icon: 'lucide:filter',
    group: '高级图表',
    w: 420,
    h: 360,
    title: '转化漏斗',
  },
  {
    type: 'heatmap',
    name: '热力图',
    icon: 'lucide:layout-grid',
    group: '高级图表',
    w: 640,
    h: 340,
    title: '分布热度',
  },
  {
    type: 'custom',
    name: '自定义',
    icon: 'lucide:code',
    group: '高级图表',
    w: 560,
    h: 340,
    title: '自定义图表',
  },
  {
    type: 'table',
    name: '明细表',
    icon: 'lucide:table',
    group: '信息',
    w: 760,
    h: 340,
    title: '明细数据',
  },
  {
    type: 'text',
    name: '文本',
    icon: 'lucide:type',
    group: '信息',
    w: 480,
    h: 120,
    title: '文本',
  },
];

/** 默认画布配置 */
export const DEFAULT_SCREEN: ReportScreenConfig = {
  width: 1920,
  height: 1080,
  background: '#0b1220',
  gap: 8,
  title: '数据大屏',
  components: [],
};

/** 图表配色（主色在组件上可覆盖） */
export const SCREEN_COLOR_PALETTE = [
  '#3ba7ff',
  '#38d9a9',
  '#ffd166',
  '#ff7a9a',
  '#a78bfa',
  '#4dd0e1',
  '#ff9f43',
  '#f765a3',
];

/** 组件最小尺寸 */
export const MIN_COMPONENT_W = 120;
export const MIN_COMPONENT_H = 80;

let seq = 0;

/** 生成组件 id */
export function nextComponentId() {
  seq += 1;
  return `c${Date.now().toString(36)}${seq}`;
}

/** 按组件类型创建画布组件 */
export function createScreenComponent(
  type: ReportScreenComponentType,
  x: number,
  y: number,
  datasetId?: number,
): ReportScreenComponent {
  const palette = SCREEN_PALETTE.find((item) => item.type === type);
  const base: ReportScreenComponent = {
    id: nextComponentId(),
    type,
    name: palette?.name ?? type,
    x: Math.max(0, Math.round(x)),
    y: Math.max(0, Math.round(y)),
    w: palette?.w ?? 400,
    h: palette?.h ?? 300,
    title: palette?.title ?? '',
    color: SCREEN_COLOR_PALETTE[0],
    showLegend: type === 'pie' || type === 'ring',
    ...(datasetId ? { datasetId } : {}),
  };
  if (type === 'text') {
    base.text = '在右侧属性面板修改文本';
  }
  if (type === 'line') {
    base.smooth = true;
  }
  if (type === 'custom') {
    base.optionJson = '';
  }
  return base;
}

/** 读取行数据时忽略大小写：后端结果列名可能被数据库转成大写 */
export function pickValue(row: Record<string, unknown>, key?: string) {
  if (!key) {
    return undefined;
  }
  if (key in row) {
    return row[key];
  }
  const lower = key.toLowerCase();
  const hit = Object.keys(row).find((item) => item.toLowerCase() === lower);
  return hit === undefined ? undefined : row[hit];
}

/** 数值转换：非数字返回 0 */
export function toNumber(value: unknown) {
  if (typeof value === 'number') {
    return Number.isFinite(value) ? value : 0;
  }
  if (typeof value === 'string' && value.trim() !== '') {
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : 0;
  }
  return 0;
}

/** 千分位 + 保留小数 */
export function formatNumber(value: unknown, digits = 0) {
  return toNumber(value).toLocaleString('zh-CN', {
    maximumFractionDigits: digits,
    minimumFractionDigits: digits,
  });
}

/** 解析数据集 DSL（数据集表里存的是 JSON 文本） */
export function parseDatasetDsl(dataset?: ReportDatasetDTO) {
  if (!dataset?.dsl) {
    return undefined;
  }
  try {
    return JSON.parse(dataset.dsl) as ReportDsl;
  } catch {
    return undefined;
  }
}

/** 字段输出别名兜底：与数据集编辑器保存时一致 */
function aliasOfField(field: ReportDslField) {
  return field.column
    ? `${field.column.replace(/\./g, '_')}${field.fn ? `_${field.fn.toLowerCase()}` : ''}`
    : '';
}

/** 数据集字段 → 维度/指标下拉选项（value 为输出别名，与查询结果列名一致） */
export interface ScreenFieldOption {
  label: string;
  value: string;
  role: 'DIMENSION' | 'MEASURE';
}

export function screenFieldOptions(dataset?: ReportDatasetDTO) {
  const options: ScreenFieldOption[] = [];
  for (const field of parseDatasetDsl(dataset)?.fields ?? []) {
    const value = field.alias || aliasOfField(field);
    if (!value) {
      continue;
    }
    options.push({
      label: field.label ? `${field.label}（${value}）` : value,
      value,
      role: field.role ?? 'DIMENSION',
    });
  }
  return options;
}

/** 数据集字段显示名映射（结果列名 → 显示名，明细表表头用） */
export function datasetLabels(dataset?: ReportDatasetDTO) {
  const labels: Record<string, string> = {};
  for (const field of parseDatasetDsl(dataset)?.fields ?? []) {
    const alias = field.alias || aliasOfField(field);
    if (alias && field.label) {
      labels[alias.toLowerCase()] = field.label;
    }
  }
  return labels;
}

/**
 * 解析报表展示配置（report_def.view_config）
 * @description 兼容空配置与旧版配置：缺失字段按默认画布补齐。
 */
export function parseScreenConfig(raw?: string): ReportScreenConfig {
  if (!raw) {
    return { ...DEFAULT_SCREEN, components: [] };
  }
  try {
    const parsed = JSON.parse(raw) as Partial<ReportScreenConfig>;
    return {
      ...DEFAULT_SCREEN,
      ...parsed,
      components: (parsed.components ?? []).map((item) => ({
        ...item,
        id: item.id || nextComponentId(),
      })),
    };
  } catch {
    return { ...DEFAULT_SCREEN, components: [] };
  }
}

/** 保存前整理画布配置：只保留必要字段，避免把运行时状态写进库 */
export function toScreenConfig(config: ReportScreenConfig): ReportScreenConfig {
  return {
    width: config.width,
    height: config.height,
    background: config.background,
    gap: config.gap,
    title: config.title,
    components: config.components.map((item) => ({ ...item })),
  };
}
