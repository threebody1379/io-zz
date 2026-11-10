/**
 * 大屏 ECharts 配置构建：把「数据集查询结果 + 组件字段映射」翻译成 ECharts option。
 * @description
 * - 数据集已由后端 DSL→SPL 聚合好，这里只负责取列与渲染，不再做二次计算（指标卡除外）；
 * - 组件可写「高级配置」(optionJson)，深合并到自动生成的 option 上，用于覆盖 / 扩展任意
 *   ECharts 能力（主题、动画、多轴、markLine、dataZoom…）；
 * - custom 类型组件只有高级配置，完全由 option 驱动。
 */
import type { ECOption } from '@vben/plugins/echarts';

import type { ScreenRows } from './types';

import type { ReportScreenComponent } from '#/api';

import {
  formatNumber,
  pickValue,
  SCREEN_COLOR_PALETTE,
  toNumber,
} from './types';

type JsonObject = Record<string, unknown>;

/** 图表通用文字 / 网格配色（大屏统一深色底） */
const AXIS_COLOR = 'rgba(196, 214, 240, 0.65)';
const SPLIT_LINE_COLOR = 'rgba(255, 255, 255, 0.08)';
const TITLE_COLOR = '#e6f0ff';
const TOOLTIP_STYLE = {
  backgroundColor: 'rgba(10, 20, 36, 0.92)',
  borderColor: 'rgba(120, 170, 255, 0.35)',
  textStyle: { color: TITLE_COLOR, fontSize: 12 },
};

/** 单个组件的配色：主色在前，其余按调色板补齐 */
function colorList(color?: string) {
  const rest = SCREEN_COLOR_PALETTE.filter((item) => item !== color);
  return color ? [color, ...rest] : [...SCREEN_COLOR_PALETTE];
}

/** #rrggbb → rgba()，用于渐变与阴影 */
function toRgba(color: string, alpha: number) {
  const hex = color.replace('#', '');
  if (hex.length !== 6) {
    return color;
  }
  const r = Number.parseInt(hex.slice(0, 2), 16);
  const g = Number.parseInt(hex.slice(2, 4), 16);
  const b = Number.parseInt(hex.slice(4, 6), 16);
  return `rgba(${r}, ${g}, ${b}, ${alpha})`;
}

/** 竖向渐变：柱体 / 面积图用，越往下越透，避免大屏底噪 */
function verticalFade(color: string, from = 0.95, to = 0.18) {
  return {
    type: 'linear' as const,
    x: 0,
    y: 0,
    x2: 0,
    y2: 1,
    colorStops: [
      { offset: 0, color: toRgba(color, from) },
      { offset: 1, color: toRgba(color, to) },
    ],
  };
}

/** 维度值转展示文本 */
function categoryText(value: unknown) {
  if (value === null || value === undefined || value === '') {
    return '-';
  }
  return String(value);
}

/** 行数据 → [{ name, value }]（按维度顺序，不做聚合） */
function toPairs(
  rows: ScreenRows,
  categoryField?: string,
  valueField?: string,
) {
  return rows.map((row) => ({
    name: categoryText(pickValue(row, categoryField)),
    value: toNumber(pickValue(row, valueField)),
  }));
}

/** 去重后的维度值 */
function uniqueCategories(pairs: { name: string }[]) {
  return [...new Set(pairs.map((item) => item.name))];
}

/** 数值标签配置 */
function valueLabel(item: ReportScreenComponent, position = 'top') {
  return {
    show: item.showLabel === true,
    position,
    color: AXIS_COLOR,
    fontSize: 11,
  } as const;
}

/** 折线 / 柱状图：可选系列字段，按系列值拆分多条 series */
function buildCartesianOption(
  item: ReportScreenComponent,
  rows: ScreenRows,
): ECOption {
  const { categoryField, valueField, seriesField } = item;
  const colors = colorList(item.color);
  const isBar = item.type === 'bar';

  if (!rows.length) {
    return { series: [] };
  }

  const categories: string[] = [];
  const categoryIndex = new Map<string, number>();
  const pushCategory = (text: string) => {
    if (!categoryIndex.has(text)) {
      categoryIndex.set(text, categories.length);
      categories.push(text);
    }
    return categoryIndex.get(text) as number;
  };

  // 有系列字段：按系列值聚合为多条线/柱；否则单系列
  const seriesMap = new Map<string, number[]>();
  for (const row of rows) {
    const category = categoryText(pickValue(row, categoryField));
    const index = pushCategory(category);
    const seriesName = seriesField
      ? categoryText(pickValue(row, seriesField))
      : (valueField ?? '数值');
    if (!seriesMap.has(seriesName)) {
      seriesMap.set(seriesName, []);
    }
    const values = seriesMap.get(seriesName) as number[];
    values[index] = (values[index] ?? 0) + toNumber(pickValue(row, valueField));
  }

  // 稀疏数组补齐 0，避免 ECharts 断点
  const series = [...seriesMap.entries()].map(([name, values], index) => {
    const color = colors[index % colors.length] ?? '#3ba7ff';
    const data = categories.map((_, i) => values[i] ?? 0);
    if (isBar) {
      return {
        name,
        type: 'bar' as const,
        barMaxWidth: 32,
        itemStyle: {
          color: verticalFade(color),
          borderRadius: [6, 6, 0, 0],
          shadowBlur: 12,
          shadowColor: toRgba(color, 0.35),
        },
        label: valueLabel(item),
        emphasis: { focus: 'series' as const },
        data,
      };
    }
    return {
      name,
      type: 'line' as const,
      smooth: item.smooth !== false,
      showSymbol: true,
      symbolSize: 6,
      itemStyle: { color },
      lineStyle: {
        width: 2.5,
        color,
        shadowBlur: 10,
        shadowColor: toRgba(color, 0.45),
      },
      areaStyle: { color: verticalFade(color, 0.35, 0) },
      label: valueLabel(item),
      emphasis: { focus: 'series' as const },
      data,
    };
  });

  return {
    color: colors,
    grid: {
      left: 12,
      right: 16,
      top: series.length > 1 ? 40 : 20,
      bottom: 8,
      containLabel: true,
    },
    legend: {
      show: item.showLegend !== false && series.length > 1,
      top: 0,
      right: 8,
      textStyle: { color: AXIS_COLOR, fontSize: 12 },
      itemWidth: 10,
      itemHeight: 10,
    },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      ...TOOLTIP_STYLE,
    },
    xAxis: {
      type: 'category',
      data: categories,
      axisLine: { lineStyle: { color: SPLIT_LINE_COLOR } },
      axisTick: { show: false },
      axisLabel: { color: AXIS_COLOR, fontSize: 12, hideOverlap: true },
    },
    yAxis: {
      type: 'value',
      axisLine: { show: false },
      axisLabel: { color: AXIS_COLOR, fontSize: 12 },
      splitLine: { lineStyle: { color: SPLIT_LINE_COLOR } },
    },
    // bar / line 分支的结构在运行时等价，这里按 ECOption 的 series 类型收口
    series: series as ECOption['series'],
  };
}

/** 饼图 / 环形图：维度为扇区名，指标为扇区值 */
function buildPieOption(
  item: ReportScreenComponent,
  rows: ScreenRows,
): ECOption {
  const colors = colorList(item.color);
  const data = toPairs(rows, item.categoryField, item.valueField).filter(
    (entry) => entry.value !== 0 || entry.name !== '-',
  );
  const isRing = item.type === 'ring';
  const showLabel = item.showLabel !== false;

  return {
    color: colors,
    legend: {
      show: item.showLegend !== false,
      type: 'scroll',
      orient: 'vertical',
      right: 4,
      top: 'center',
      textStyle: { color: AXIS_COLOR, fontSize: 12 },
      itemWidth: 10,
      itemHeight: 10,
    },
    tooltip: { trigger: 'item', ...TOOLTIP_STYLE },
    series: [
      {
        type: 'pie',
        radius: isRing ? ['48%', '68%'] : ['0%', '66%'],
        center: item.showLegend === false ? ['50%', '54%'] : ['38%', '54%'],
        avoidLabelOverlap: true,
        padAngle: 1,
        itemStyle: {
          borderRadius: 6,
          borderColor: 'rgba(11, 18, 32, 0.9)',
          borderWidth: 2,
        },
        label: {
          show: showLabel,
          color: AXIS_COLOR,
          fontSize: 12,
          formatter: '{b}\n{d}%',
        },
        labelLine: {
          show: showLabel,
          length: 8,
          length2: 8,
          lineStyle: { color: SPLIT_LINE_COLOR },
        },
        emphasis: {
          scale: true,
          scaleSize: 6,
          itemStyle: {
            shadowBlur: 18,
            shadowColor: toRgba((item.color ?? colors[0]) as string, 0.45),
          },
        },
        data,
      },
    ],
  };
}

/** 仪表盘：单值指标（多行时求和） */
function buildGaugeOption(
  item: ReportScreenComponent,
  rows: ScreenRows,
): ECOption {
  const color = item.color ?? SCREEN_COLOR_PALETTE[0];
  const value = statValueOf(item, rows);
  const max = Math.max(
    Math.ceil(value * 1.2),
    Math.ceil(value + Math.abs(value) * 0.2),
    100,
  );
  const name =
    categoryText(pickValue(rows[0] ?? {}, item.categoryField)) !== '-'
      ? categoryText(pickValue(rows[0] ?? {}, item.categoryField))
      : (item.title ?? '');

  return {
    tooltip: { trigger: 'item', ...TOOLTIP_STYLE },
    series: [
      {
        type: 'gauge',
        startAngle: 210,
        endAngle: -30,
        min: 0,
        max,
        radius: '82%',
        center: ['50%', '58%'],
        progress: {
          show: true,
          width: 12,
          roundCap: true,
          itemStyle: { color },
        },
        axisLine: {
          lineStyle: { width: 12, color: [[1, 'rgba(255,255,255,0.08)']] },
        },
        axisTick: { show: false },
        splitLine: { distance: -12, length: 8, lineStyle: { color: SPLIT_LINE_COLOR } },
        axisLabel: { color: AXIS_COLOR, fontSize: 10, distance: 16 },
        pointer: { width: 5, itemStyle: { color } },
        anchor: { show: true, size: 10, itemStyle: { color } },
        detail: {
          valueAnimation: true,
          offsetCenter: [0, '46%'],
          fontSize: 26,
          fontWeight: 600,
          color: TITLE_COLOR,
          formatter: (value: number) => `${formatNumber(value, 0)}${item.unit ?? ''}`,
        },
        title: { show: false },
        data: [{ value, name }],
      },
    ],
  };
}

/** 雷达图：维度为指示器，指标为各指示器数值（多行时取前 N 个维度） */
function buildRadarOption(
  item: ReportScreenComponent,
  rows: ScreenRows,
): ECOption {
  const color = item.color ?? SCREEN_COLOR_PALETTE[0] ?? '#3ba7ff';
  const pairs = toPairs(rows, item.categoryField, item.valueField);
  const indicator = pairs.map((pair) => ({
    name: pair.name,
    max: Math.max(Math.ceil(pair.value * 1.2), pair.value + 1),
  }));

  return {
    color: colorList(item.color),
    tooltip: { trigger: 'item', ...TOOLTIP_STYLE },
    radar: {
      radius: '66%',
      center: ['50%', '54%'],
      indicator,
      axisName: { color: AXIS_COLOR, fontSize: 11 },
      axisLine: { lineStyle: { color: SPLIT_LINE_COLOR } },
      splitLine: { lineStyle: { color: SPLIT_LINE_COLOR } },
      splitArea: {
        areaStyle: { color: ['rgba(59,167,255,0.04)', 'rgba(59,167,255,0.08)'] },
      },
    },
    series: [
      {
        type: 'radar',
        symbolSize: 5,
        lineStyle: { width: 2, color, shadowBlur: 10, shadowColor: toRgba(color, 0.4) },
        itemStyle: { color },
        areaStyle: { color: toRgba(color, 0.22) },
        data: [{ value: pairs.map((pair) => pair.value), name: item.title ?? '' }],
      },
    ],
  };
}

/** 散点图：X 轴维度值、Y 轴指标值，可按系列字段分组着色 */
function buildScatterOption(
  item: ReportScreenComponent,
  rows: ScreenRows,
): ECOption {
  const colors = colorList(item.color);
  const groups = new Map<string, [number, number][]>();
  for (const row of rows) {
    const key = item.seriesField
      ? categoryText(pickValue(row, item.seriesField))
      : (item.title ?? '数据');
    if (!groups.has(key)) {
      groups.set(key, []);
    }
    (groups.get(key) as [number, number][]).push([
      toNumber(pickValue(row, item.categoryField)),
      toNumber(pickValue(row, item.valueField)),
    ]);
  }

  const series = [...groups.entries()].map(([name, data], index) => {
    const color = colors[index % colors.length] as string;
    return {
      name,
      type: 'scatter' as const,
      symbolSize: 10,
      data,
      itemStyle: {
        color,
        opacity: 0.85,
        shadowBlur: 10,
        shadowColor: toRgba(color, 0.5),
      },
      emphasis: { scale: 1.4, itemStyle: { opacity: 1 } },
    };
  });

  return {
    color: colors,
    grid: { left: 12, right: 18, top: 28, bottom: 8, containLabel: true },
    legend: {
      show: item.showLegend !== false && series.length > 1,
      top: 0,
      right: 8,
      textStyle: { color: AXIS_COLOR, fontSize: 12 },
      itemWidth: 10,
      itemHeight: 10,
    },
    tooltip: {
      trigger: 'item',
      ...TOOLTIP_STYLE,
      valueFormatter: (value: unknown) => formatNumber(value, 2),
    },
    xAxis: {
      type: 'value',
      name: item.categoryField ?? '',
      nameTextStyle: { color: AXIS_COLOR, fontSize: 11 },
      axisLabel: { color: AXIS_COLOR, fontSize: 11 },
      axisLine: { show: false },
      splitLine: { lineStyle: { color: SPLIT_LINE_COLOR } },
    },
    yAxis: {
      type: 'value',
      name: item.valueField ?? '',
      nameTextStyle: { color: AXIS_COLOR, fontSize: 11 },
      axisLabel: { color: AXIS_COLOR, fontSize: 11 },
      axisLine: { show: false },
      splitLine: { lineStyle: { color: SPLIT_LINE_COLOR } },
    },
    series,
  };
}

/** 漏斗图：维度为阶段名，指标为阶段值（降序） */
function buildFunnelOption(
  item: ReportScreenComponent,
  rows: ScreenRows,
): ECOption {
  const colors = colorList(item.color);
  const data = toPairs(rows, item.categoryField, item.valueField)
    .sort((a, b) => b.value - a.value)
    .map((entry, index) => ({
      ...entry,
      itemStyle: { color: colors[index % colors.length] as string },
    }));

  return {
    color: colors,
    tooltip: { trigger: 'item', ...TOOLTIP_STYLE },
    legend: {
      show: item.showLegend === true,
      orient: 'vertical',
      right: 8,
      top: 'center',
      textStyle: { color: AXIS_COLOR, fontSize: 12 },
      itemWidth: 10,
      itemHeight: 10,
    },
    series: [
      {
        type: 'funnel',
        left: item.showLegend === true ? '8%' : '12%',
        right: item.showLegend === true ? '28%' : '12%',
        top: 16,
        bottom: 16,
        sort: 'descending',
        gap: 2,
        minSize: '20%',
        label: {
          show: true,
          position: 'inside',
          color: '#dbeafe',
          fontSize: 12,
          formatter: '{b} {c}',
        },
        labelLine: { show: false },
        itemStyle: {
          borderColor: 'rgba(11, 18, 32, 0.9)',
          borderWidth: 1,
          opacity: 0.92,
        },
        emphasis: { label: { fontSize: 13 } },
        data,
      },
    ],
  };
}

/** 热力图：X 轴维度、系列字段作 Y 轴、指标作热度值 */
function buildHeatmapOption(
  item: ReportScreenComponent,
  rows: ScreenRows,
): ECOption {
  const colors = colorList(item.color);
  const pairs = toPairs(rows, item.categoryField, item.valueField);
  const xs = uniqueCategories(pairs);
  // 系列字段作 Y 轴；未配置时退化为单行热度（只有指标名一栏）
  const singleRow = item.valueField ?? '数值';
  const yNameOf = (row: Record<string, unknown>) =>
    item.seriesField
      ? categoryText(pickValue(row, item.seriesField))
      : singleRow;
  const ys = item.seriesField
    ? [...new Set(rows.map((row) => yNameOf(row)))]
    : [singleRow];
  const xIndex = new Map(xs.map((name, index) => [name, index]));
  const yIndex = new Map(ys.map((name, index) => [name, index]));
  const values: [number, number, number][] = [];
  let max = 0;
  for (const row of rows) {
    const x = xIndex.get(categoryText(pickValue(row, item.categoryField)));
    const y = yIndex.get(yNameOf(row));
    const value = toNumber(pickValue(row, item.valueField));
    if (x === undefined || y === undefined) {
      continue;
    }
    max = Math.max(max, value);
    values.push([x, y, value]);
  }

  return {
    tooltip: { position: 'top', ...TOOLTIP_STYLE },
    grid: { left: 12, right: 18, top: 16, bottom: 48, containLabel: true },
    xAxis: {
      type: 'category',
      data: xs,
      splitArea: { show: true },
      axisLine: { lineStyle: { color: SPLIT_LINE_COLOR } },
      axisTick: { show: false },
      axisLabel: { color: AXIS_COLOR, fontSize: 11, hideOverlap: true },
    },
    yAxis: {
      type: 'category',
      data: ys,
      splitArea: { show: true },
      axisLine: { lineStyle: { color: SPLIT_LINE_COLOR } },
      axisTick: { show: false },
      axisLabel: { color: AXIS_COLOR, fontSize: 11 },
    },
    visualMap: {
      min: 0,
      max: max || 1,
      calculable: false,
      orient: 'horizontal',
      left: 'center',
      bottom: 4,
      textStyle: { color: AXIS_COLOR, fontSize: 10 },
      inRange: {
        color: [
          toRgba(colors[0] as string, 0.12),
          toRgba(colors[0] as string, 0.45),
          colors[0] as string,
        ],
      },
    },
    series: [
      {
        type: 'heatmap',
        data: values,
        label: {
          show: item.showLabel === true,
          color: '#0b1220',
          fontSize: 10,
        },
        itemStyle: {
          borderRadius: 4,
          borderColor: 'rgba(11, 18, 32, 0.6)',
          borderWidth: 1,
        },
        emphasis: {
          itemStyle: { shadowBlur: 10, shadowColor: 'rgba(0, 0, 0, 0.45)' },
        },
      },
    ],
  };
}

/** 是否普通对象（用于 option 深合并） */
function isPlainObject(value: unknown): value is JsonObject {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/** 深合并：对象递归合并，数组与标量直接覆盖 */
function mergeOption(base: JsonObject, patch: JsonObject): JsonObject {
  const result: JsonObject = { ...base };
  for (const [key, value] of Object.entries(patch)) {
    const current = result[key];
    result[key] =
      isPlainObject(current) && isPlainObject(value)
        ? mergeOption(current, value)
        : value;
  }
  return result;
}

/** 解析组件的高级 option 配置，非法 JSON 直接忽略 */
function parseOptionJson(raw?: string) {
  if (!raw?.trim()) {
    return undefined;
  }
  try {
    const parsed = JSON.parse(raw) as unknown;
    return isPlainObject(parsed) ? parsed : undefined;
  } catch {
    return undefined;
  }
}

/** 按组件类型构建基础 option（非图表类型返回空配置） */
function buildBaseOption(
  item: ReportScreenComponent,
  rows: ScreenRows,
): ECOption {
  switch (item.type) {
    case 'bar':
    case 'line': {
      return buildCartesianOption(item, rows);
    }
    case 'funnel': {
      return buildFunnelOption(item, rows);
    }
    case 'gauge': {
      return buildGaugeOption(item, rows);
    }
    case 'heatmap': {
      return buildHeatmapOption(item, rows);
    }
    case 'pie':
    case 'ring': {
      return buildPieOption(item, rows);
    }
    case 'radar': {
      return buildRadarOption(item, rows);
    }
    case 'scatter': {
      return buildScatterOption(item, rows);
    }
    default: {
      return {};
    }
  }
}

/**
 * 按组件类型构建 ECharts option
 * @description 自动生成的 option 会与组件的高级配置（optionJson）深合并，后者优先级更高。
 */
export function buildChartOption(
  item: ReportScreenComponent,
  rows: ScreenRows,
): ECOption {
  const base = buildBaseOption(item, rows);
  const patch = parseOptionJson(item.optionJson);
  if (!patch) {
    return base;
  }
  return mergeOption(base as unknown as JsonObject, patch) as unknown as ECOption;
}

/** 指标卡取值：优先取单行指标，多行时求和（后端已按维度聚合，通常是单行） */
export function statValueOf(item: ReportScreenComponent, rows: ScreenRows) {
  const list = rows ?? [];
  if (list.length === 0) {
    return 0;
  }
  if (list.length === 1) {
    return toNumber(
      pickValue(list[0] as Record<string, unknown>, item.valueField),
    );
  }
  return list.reduce(
    (sum, row) => sum + toNumber(pickValue(row, item.valueField)),
    0,
  );
}
