import type { AppStatRow } from '#/api';

import { computed, ref } from 'vue';

import { getAppStatApi, getAppStatusOptions } from '#/api';

/**
 * 应用量统计（POST /iam/app/stat）
 * @description 与用户量/角色量/权限量统计（use-user-stat / use-role-stat / use-resource-stat）
 * 同构：分析页「应用量」指标卡与「应用量统计」图表共用同一份数据，仅请求一次
 * - 统计参数同 /account-session/stat：stat.groupByFields=['status']、items 指定 COUNT 聚合与别名
 * - 不传过滤字段，统计全量应用（即全局应用量）
 */

/** COUNT 聚合别名（显式指定，便于从返回行稳定取数） */
const APP_COUNT_ALIAS = 'appCount';

/** 是否已发起过请求 */
let requested = false;

const loading = ref(false);
/** 按状态分组的原始统计行 */
const rows = ref<AppStatRow[]>([]);
/** 状态编码 → 名称（用于图例/标签展示） */
const statusMap = ref<Record<string, string>>({});

/** 分组维度切片（名称 + 数量），供图表/指标直接消费 */
export interface AppStatSlice {
  name: string;
  value: number;
}

/** 数值兜底：非法数值统一按 0 处理 */
function toNumber(value: unknown): number {
  const num = Number(value);
  return Number.isFinite(num) ? num : 0;
}

/**
 * 取单行的 COUNT 结果
 * @description 优先取指定 alias；后端未回吐 alias 时，回退取除分组字段外的第一个数值
 */
function pickCount(row: AppStatRow): number {
  if (row[APP_COUNT_ALIAS] !== undefined) {
    return toNumber(row[APP_COUNT_ALIAS]);
  }
  const hit = Object.entries(row).find(([key]) => key !== 'status');
  return toNumber(hit?.[1]);
}

/** 状态编码 → 应用数 */
const statusCounts = computed(() => {
  const counts = new Map<string, number>();
  for (const row of rows.value) {
    counts.set(String(row.status ?? ''), pickCount(row));
  }
  return counts;
});

/** 状态分布切片（字典顺序在前、未知编码在后，保证图例顺序稳定） */
const statusSlices = computed<AppStatSlice[]>(() => {
  const counts = statusCounts.value;
  const options = Object.entries(statusMap.value).map(
    ([code, name]) => [code, name] as const,
  );
  const known = options
    .filter(([code]) => counts.has(code))
    .map(([code, name]) => ({ name, value: counts.get(code) ?? 0 }));
  const unknown = [...counts.entries()]
    .filter(([code]) => !options.some(([c]) => c === code))
    .map(([code, value]) => ({ name: code || '未知', value }));
  return [...known, ...unknown];
});

/** 应用总量（各状态计数之和） */
const totalCount = computed(() =>
  statusSlices.value.reduce((sum, item) => sum + item.value, 0),
);

/** 启用应用数 */
const enabledCount = computed(() => statusCounts.value.get('ENABLE') ?? 0);

/**
 * 加载应用量统计（全局）
 * @param force 是否强制重新请求（默认同一次会话只请求一次）
 */
async function loadAppStat(force = false) {
  if (requested && !force) {
    return;
  }
  requested = true;
  loading.value = true;
  try {
    const [statRows, options] = await Promise.all([
      getAppStatApi({
        stat: {
          groupByFields: [{ field: 'status' }],
          items: [
            {
              alias: APP_COUNT_ALIAS,
              field: 'id',
              statType: 'COUNT',
            },
          ],
        },
      }),
      getAppStatusOptions(),
    ]);
    rows.value = statRows;
    statusMap.value = Object.fromEntries(
      options.map((item) => [item.code, item.name]),
    );
  } catch {
    // 统计失败时保留上一次数据，并复位标记允许下次重试
    requested = false;
  } finally {
    loading.value = false;
  }
}

/** 应用量统计（按状态分组的计数聚合，全局） */
export function useAppStat() {
  return {
    enabledCount,
    loadAppStat,
    loading,
    statusSlices,
    totalCount,
  };
}
