import { computed, ref } from 'vue';

import { getAccountSessionStatApi } from '#/api';

/**
 * 用户登录趋势统计（POST /iam/account-session/stat，按登录日期分组）
 * @description 分析页「用户登录趋势」图表使用，按 date(loginTime) 截断日期后分组、COUNT 聚合；
 * 与登录量统计（use-login-stat）同走 /account-session/stat，但此处按日期维度观察每日登录次数走势
 * - 统计参数同 /account-session/stat：stat.groupByFields=[{ field: 'loginTime', function: 'date', alias: 'loginDate' }]、
 *   items 指定 COUNT 聚合与别名
 * - 不传 accountId，统计全量登录会话（即全局每日登录量）
 */

/** COUNT 聚合别名（显式指定，便于从返回行稳定取数） */
const LOGIN_COUNT_ALIAS = 'loginCount';

/** 分组字段（按登录日期截断） */
const GROUP_FIELD = 'loginTime';
/** 分组函数：date → GROUP BY date(`login_time`)（后端 GroupField.function） */
const GROUP_FUNC = 'date';
/** 分组结果别名（作为返回 JSON 的 key，便于取数） */
const DATE_ALIAS = 'loginDate';

/** 是否已发起过请求 */
let requested = false;

const loading = ref(false);
/** 按登录日期分组的原始统计行 */
const rows = ref<Record<string, unknown>[]>([]);

/** 单点（日期 + 登录量） */
export interface LoginTrendPoint {
  /** 登录日期（YYYY-MM-DD） */
  date: string;
  /** 当日登录次数 */
  value: number;
}

/** 数值兜底：非法数值统一按 0 处理 */
function toNumber(value: unknown): number {
  const num = Number(value);
  return Number.isFinite(num) ? num : 0;
}

/**
 * 取单行的日期分组值
 * @description 优先取显式别名 loginDate；未命中时回退取除计数别名外的首个 key
 */
function pickDate(row: Record<string, unknown>): string {
  if (row[DATE_ALIAS] !== undefined) {
    return String(row[DATE_ALIAS]);
  }
  const hit = Object.keys(row).find((key) => key !== LOGIN_COUNT_ALIAS);
  return hit ? String(row[hit]) : '';
}

/**
 * 取单行的 COUNT 结果
 * @description 优先取指定 alias；未命中时回退取除日期分组字段外的首个数值
 */
function pickCount(row: Record<string, unknown>): number {
  if (row[LOGIN_COUNT_ALIAS] !== undefined) {
    return toNumber(row[LOGIN_COUNT_ALIAS]);
  }
  const dateKey = pickDate(row);
  const hit = Object.entries(row).find(
    ([key, val]) => key !== dateKey && typeof val === 'number',
  );
  return toNumber(hit?.[1]);
}

/** 趋势点（按日期升序，日期归一化为 YYYY-MM-DD 便于展示） */
const points = computed<LoginTrendPoint[]>(() => {
  return rows.value
    .map((row) => {
      const raw = pickDate(row);
      // 数据库 date() 可能回吐 'YYYY-MM-DD' 或带时分秒，统一取前 10 位
      const date = raw.length > 10 ? raw.slice(0, 10) : raw;
      return { date, value: pickCount(row) };
    })
    .filter((item) => item.date)
    .toSorted((a, b) => a.date.localeCompare(b.date));
});

/** 趋势日期列表（升序） */
const dates = computed(() => points.value.map((item) => item.date));
/** 趋势数值列表（与 dates 顺序一致） */
const values = computed(() => points.value.map((item) => item.value));

/**
 * 加载用户登录趋势（按日期分组，全局）
 * @param force 是否强制重新请求（默认同一次会话只请求一次）
 */
async function loadLoginTrend(force = false) {
  if (requested && !force) {
    return;
  }
  requested = true;
  loading.value = true;
  try {
    rows.value = await getAccountSessionStatApi({
      stat: {
        groupByFields: [
          { field: GROUP_FIELD, function: GROUP_FUNC, alias: DATE_ALIAS },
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

/** 用户登录趋势（按登录日期分组的每日登录量） */
export function useSessionLoginTrend() {
  return {
    loadLoginTrend,
    loading,
    points,
    dates,
    values,
  };
}
