import { computed, ref } from 'vue';

import { getAccountSessionStatApi } from '#/api';

/**
 * 月登录量统计（POST /iam/account-session/stat，按登录月份分组）
 * @description 分析页「月登录量」图表使用，按 month(loginTime) 截断月份后分组、COUNT 聚合；
 * 与登录趋势（use-session-login-trend）同走 /account-session/stat，但此处按月份维度观察各月登录次数
 * - 统计参数：stat.groupByFields=[{ field: 'loginTime', function: 'month', alias: 'loginMonth' }]、
 *   items 指定 COUNT 聚合与别名
 * - 不传 accountId，统计全量登录会话（即全局各月登录量，按月份 1-12 聚合）
 */

/** COUNT 聚合别名（显式指定，便于从返回行稳定取数） */
const LOGIN_COUNT_ALIAS = 'loginCount';

/** 分组字段（按登录月份截断） */
const GROUP_FIELD = 'loginTime';
/** 分组函数：month → GROUP BY month(`login_time`)（后端 GroupField.function） */
const GROUP_FUNC = 'month';
/** 分组结果别名（作为返回 JSON 的 key，便于取数） */
const MONTH_ALIAS = 'loginMonth';

/** 是否已发起过请求 */
let requested = false;

const loading = ref(false);
/** 按登录月份分组的原始统计行 */
const rows = ref<Record<string, unknown>[]>([]);

/** 单月（月份序号 + 标签 + 登录量） */
export interface LoginMonthPoint {
  /** 月份序号 1-12 */
  month: number;
  /** 标签，如 '9月' */
  label: string;
  /** 当月登录次数 */
  value: number;
}

/** 数值兜底：非法数值统一按 0 处理 */
function toNumber(value: unknown): number {
  const num = Number(value);
  return Number.isFinite(num) ? num : 0;
}

/** 12 个月份桶（1-12 升序，缺失月份补 0） */
const points = computed<LoginMonthPoint[]>(() => {
  const buckets = new Map<number, number>();
  for (let m = 1; m <= 12; m++) buckets.set(m, 0);
  for (const row of rows.value) {
    const month = toNumber(row[MONTH_ALIAS]);
    if (month >= 1 && month <= 12) {
      buckets.set(month, toNumber(row[LOGIN_COUNT_ALIAS]));
    }
  }
  return Array.from({ length: 12 }, (_item, index) => {
    const month = index + 1;
    return { month, label: `${month}月`, value: buckets.get(month) ?? 0 };
  });
});

/** 月份标签列表（1月..12月） */
const labels = computed(() => points.value.map((item) => item.label));
/** 各月登录量列表（与 labels 顺序一致） */
const values = computed(() => points.value.map((item) => item.value));

/**
 * 加载月登录量（按月份分组，全局）
 * @param force 是否强制重新请求（默认同一次会话只请求一次）
 */
async function loadLoginMonth(force = false) {
  if (requested && !force) {
    return;
  }
  requested = true;
  loading.value = true;
  try {
    rows.value = await getAccountSessionStatApi({
      stat: {
        groupByFields: [
          { field: GROUP_FIELD, function: GROUP_FUNC, alias: MONTH_ALIAS },
        ],
        items: [
          {
            alias: LOGIN_COUNT_ALIAS,
            field: 'loginTime',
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

/** 月登录量（按登录月份 1-12 分组的各月登录量） */
export function useSessionLoginMonth() {
  return {
    loadLoginMonth,
    loading,
    points,
    labels,
    values,
  };
}
