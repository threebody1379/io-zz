import type { OplogStatRow } from '#/api';

import { computed, ref } from 'vue';

import { getOplogStatApi } from '#/api';

/**
 * 操作量统计（POST /infra/oplog/stat，按来源服务分组）
 * @description 与用户量/角色量/权限量统计（use-user-stat 等）同构：
 * 分析页「访问来源」图表共用同一份数据，仅请求一次
 * - 统计参数同 /account-session/stat：stat.groupByFields=['serverName']、items 指定 COUNT 聚合与别名
 * - 不传过滤字段，统计全量操作日志（即全局操作量，按来源服务名分组）
 */

/** COUNT 聚合别名（显式指定，便于从返回行稳定取数） */
const OPLLOG_COUNT_ALIAS = 'oplogCount';

/** 分组字段（来源服务名） */
const GROUP_FIELD = 'serverName';

/** 是否已发起过请求 */
let requested = false;

const loading = ref(false);
/** 按来源服务分组的原始统计行 */
const rows = ref<OplogStatRow[]>([]);

/** 分组维度切片（服务名 + 数量），供图表直接消费 */
export interface OplogStatSlice {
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
function pickCount(row: OplogStatRow): number {
  if (row[OPLLOG_COUNT_ALIAS] !== undefined) {
    return toNumber(row[OPLLOG_COUNT_ALIAS]);
  }
  const hit = Object.entries(row).find(([key]) => key !== GROUP_FIELD);
  return toNumber(hit?.[1]);
}

/** 按来源服务分组切片（过滤空服务名，按数量降序） */
const slices = computed<OplogStatSlice[]>(() => {
  const map = new Map<string, number>();
  for (const row of rows.value) {
    const name = String(row[GROUP_FIELD] ?? '').trim();
    if (!name) {
      continue;
    }
    map.set(name, (map.get(name) ?? 0) + pickCount(row));
  }
  return [...map.entries()]
    .map(([name, value]) => ({ name, value }))
    .toSorted((a, b) => b.value - a.value);
});

/** 操作总量（各来源服务计数之和） */
const totalCount = computed(() =>
  slices.value.reduce((sum, item) => sum + item.value, 0),
);

/**
 * 加载操作量统计（按来源服务分组，全局）
 * @param force 是否强制重新请求（默认同一次会话只请求一次）
 */
async function loadOplogStat(force = false) {
  if (requested && !force) {
    return;
  }
  requested = true;
  loading.value = true;
  try {
    rows.value = await getOplogStatApi({
      stat: {
        groupByFields: [{ field: GROUP_FIELD }],
        items: [
          {
            alias: OPLLOG_COUNT_ALIAS,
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

/** 操作量统计（按来源服务分组的计数聚合，全局） */
export function useOplogStat() {
  return {
    loadOplogStat,
    loading,
    slices,
    totalCount,
  };
}
