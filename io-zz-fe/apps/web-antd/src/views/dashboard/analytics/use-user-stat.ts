import type { AccountStatRow } from '#/api';

import { computed, ref } from 'vue';

import { ENABLE_STATUS_OPTIONS, getAccountStatApi } from '#/api';

/**
 * 用户量统计（POST /iam/account/stat）
 * @description 分析页「用户量」指标卡与「用户量统计」图表共用同一份数据：
 * - 统计参数同 /account-session/stat：stat.groupByFields 指定分组字段，
 *   items 指定聚合方式与结果别名
 * - 模块级状态 + requested 标记：多个消费方共享一次请求，请求失败允许下次重试
 */

/** COUNT 聚合别名（显式指定，便于从返回行稳定取数） */
const USER_COUNT_ALIAS = 'userCount';

/** 是否已发起过请求 */
let requested = false;

const loading = ref(false);
/** 按状态分组的原始统计行 */
const rows = ref<AccountStatRow[]>([]);

/** 分组维度切片（名称 + 数量），图表/指标直接消费 */
export interface UserStatSlice {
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
 * @description 优先取指定 alias；后端未回吐 alias 时，
 * 回退取除分组字段（status）外的第一个数值
 */
function pickCount(row: AccountStatRow): number {
  if (row[USER_COUNT_ALIAS] !== undefined) {
    return toNumber(row[USER_COUNT_ALIAS]);
  }
  const hit = Object.entries(row).find(([key]) => key !== 'status');
  return toNumber(hit?.[1]);
}

/** 状态编码 → 用户数 */
const statusCounts = computed(() => {
  const counts = new Map<string, number>();
  for (const row of rows.value) {
    counts.set(String(row.status ?? ''), pickCount(row));
  }
  return counts;
});

/** 状态分布切片（字典顺序在前、未知编码在后，保证图例顺序稳定） */
const statusSlices = computed<UserStatSlice[]>(() => {
  const counts = statusCounts.value;
  const known = ENABLE_STATUS_OPTIONS.filter((option) => counts.has(option.code)).map(
    (option) => ({
      name: option.name,
      value: counts.get(option.code) ?? 0,
    }),
  );
  const unknown = [...counts.entries()]
    .filter(
      ([code]) => !ENABLE_STATUS_OPTIONS.some((option) => option.code === code),
    )
    .map(([code, value]) => ({ name: code || '未知', value }));
  return [...known, ...unknown];
});

/** 用户总量（各状态计数之和） */
const totalCount = computed(() =>
  statusSlices.value.reduce((sum, item) => sum + item.value, 0),
);

/** 启用用户数 */
const enabledCount = computed(() => statusCounts.value.get('ENABLE') ?? 0);

/**
 * 加载用户量统计
 * @param force 是否强制重新请求（默认同一次会话只请求一次）
 */
async function loadUserStat(force = false) {
  if (requested && !force) {
    return;
  }
  requested = true;
  loading.value = true;
  try {
    rows.value = await getAccountStatApi({
      stat: {
        groupByFields: [{ field: 'status' }],
        items: [
          {
            alias: USER_COUNT_ALIAS,
            field: 'id',
            statType: 'COUNT',
          },
        ],
      },
    });
  } catch {
    // 统计失败时保留上一次数据，并复位标记允许下次重试
    requested = false;
  } finally {
    loading.value = false;
  }
}

/** 用户量统计（按状态分组的计数聚合） */
export function useUserStat() {
  return {
    enabledCount,
    loadUserStat,
    loading,
    statusSlices,
    totalCount,
  };
}
