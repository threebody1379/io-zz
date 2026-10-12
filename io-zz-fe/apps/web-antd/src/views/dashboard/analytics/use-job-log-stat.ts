import type { JobLogStatRow } from '#/api';

import { computed, ref } from 'vue';

import { getJobLogStatApi } from '#/api';

/**
 * 任务量统计（POST /infra/job-log/stat，按来源服务分组）
 * @description 与操作量统计（use-oplog-stat）同构：
 * 分析页「任务日志统计」图表共用同一份数据，仅请求一次
 * - 统计参数同 /oplog/stat：stat.groupByFields=['serverName']、items 指定 COUNT 聚合与别名
 * - 不传过滤字段，统计全量任务日志（即全局任务量，按来源服务名分组）
 */

/** COUNT 聚合别名（显式指定，便于从返回行稳定取数） */
const JOBLOG_COUNT_ALIAS = 'jobLogCount';

/** 分组字段（来源服务名） */
const GROUP_FIELD = 'serverName';

/** 是否已发起过请求 */
let requested = false;

const loading = ref(false);
/** 按来源服务分组的原始统计行 */
const rows = ref<JobLogStatRow[]>([]);

/** 分组维度切片（服务名 + 数量），供图表直接消费 */
export interface JobLogStatSlice {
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
function pickCount(row: JobLogStatRow): number {
  if (row[JOBLOG_COUNT_ALIAS] !== undefined) {
    return toNumber(row[JOBLOG_COUNT_ALIAS]);
  }
  const hit = Object.entries(row).find(([key]) => key !== GROUP_FIELD);
  return toNumber(hit?.[1]);
}

/** 按来源服务分组切片（过滤空服务名，按数量降序） */
const slices = computed<JobLogStatSlice[]>(() => {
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

/** 任务总量（各来源服务计数之和） */
const totalCount = computed(() =>
  slices.value.reduce((sum, item) => sum + item.value, 0),
);

/**
 * 加载任务量统计（按来源服务分组，全局）
 * @param force 是否强制重新请求（默认同一次会话只请求一次）
 */
async function loadJobLogStat(force = false) {
  if (requested && !force) {
    return;
  }
  requested = true;
  loading.value = true;
  try {
    rows.value = await getJobLogStatApi({
      stat: {
        groupByFields: [{ field: GROUP_FIELD }],
        items: [
          {
            alias: JOBLOG_COUNT_ALIAS,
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

/** 任务量统计（按来源服务分组的计数聚合，全局） */
export function useJobLogStat() {
  return {
    loadJobLogStat,
    loading,
    slices,
    totalCount,
  };
}
