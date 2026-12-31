import type { AccountSessionLoginStatRow } from '#/api';

import { computed, ref } from 'vue';

import { getAccountSessionLoginTypeOptions, getAccountSessionStatApi } from '#/api';

/**
 * 登录量统计（POST /iam/account-session/stat，全局）
 * @description 与用户量统计（use-user-stat）同构：分析页「登录量」指标卡与「登录量统计」图表共用
 * 同一份数据，仅请求一次
 * - 统计参数同 /account-session/stat：stat.groupByFields=['loginType']、items 指定 COUNT 聚合与别名
 * - 不传 accountId，统计全量登录会话（即全局登录量）
 */

/** COUNT 聚合别名（显式指定，便于从返回行稳定取数） */
const LOGIN_COUNT_ALIAS = 'loginCount';

/** 是否已发起过请求 */
let requested = false;

const loading = ref(false);
/** 按登录方式分组的原始统计行 */
const rows = ref<AccountSessionLoginStatRow[]>([]);
/** 登录方式编码 → 名称（用于图例/标签展示） */
const loginTypeMap = ref<Record<string, string>>({});

/** 分组维度切片（名称 + 数量），供图表/指标直接消费 */
export interface LoginStatSlice {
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
function pickCount(row: AccountSessionLoginStatRow): number {
  if (row[LOGIN_COUNT_ALIAS] !== undefined) {
    return toNumber(row[LOGIN_COUNT_ALIAS]);
  }
  const hit = Object.entries(row).find(([key]) => key !== 'loginType');
  return toNumber(hit?.[1]);
}

/** 按登录方式分布切片（按字典顺序，未知编码在尾部） */
const loginTypeSlices = computed<LoginStatSlice[]>(() => {
  const counts = new Map<string, number>();
  for (const row of rows.value) {
    const loginType = String(row.loginType ?? '');
    counts.set(loginType, pickCount(row));
  }
  const options = Object.entries(loginTypeMap.value).map(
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

/** 登录总量（各登录方式计数之和） */
const totalLoginCount = computed(() =>
  loginTypeSlices.value.reduce((sum, item) => sum + item.value, 0),
);

/**
 * 加载登录量统计（全局）
 * @param force 是否强制重新请求（默认同一次会话只请求一次）
 */
async function loadLoginStat(force = false) {
  if (requested && !force) {
    return;
  }
  requested = true;
  loading.value = true;
  try {
    const [statRows, options] = await Promise.all([
      getAccountSessionStatApi({
        stat: {
          groupByFields: [{ field: 'loginType' }],
          items: [
            {
              alias: LOGIN_COUNT_ALIAS,
              field: 'loginType',
              statType: 'COUNT',
            },
          ],
        },
      }),
      getAccountSessionLoginTypeOptions(),
    ]);
    rows.value = statRows;
    loginTypeMap.value = Object.fromEntries(
      options.map((item) => [item.code, item.name]),
    );
  } catch {
    // 统计失败时保留上一次数据，并复位标记允许下次重试
    requested = false;
  } finally {
    loading.value = false;
  }
}

/** 登录量统计（按登录方式分组的计数聚合，全局） */
export function useLoginStat() {
  return {
    loadLoginStat,
    loading,
    loginTypeSlices,
    totalLoginCount,
  };
}
