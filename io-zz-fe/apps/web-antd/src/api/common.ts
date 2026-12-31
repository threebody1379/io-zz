/**
 * iam-server 通用类型与工具
 * @description 供 post/user/role 等模块共用：
 * - 枚举类型与字典选项（与后端 EnableEnum/GenderEnum/OrderEnum/DeletedEnum 等对应）
 * - 分页请求/响应泛型（PageParams / PageResult<T>）
 * - 实体公共审计字段（BaseDTO）
 * - web-options 字典请求缓存（同一资源路径全局仅请求一次，失败自动重试）
 *
 * 审计字段规范（团队约定，适用于所有模块）：
 * - 新增/编辑（upsert/save）请求参数一律不得包含审计字段——
 *   creator/creatorId/createTime/modifier/modifierId/modifyTime/WebOperator 等
 *   均由后端从登录上下文注入，前端只传业务字段（见 BaseUpsertParams）。
 * - 上述字段仅可在查询/详情接口的响应体中读取并用于展示，禁止回传。
 */

/** 启用/禁用（对应后端 EnableEnum） */
export type EnableStatus = 'DISABLE' | 'ENABLE';

/** 性别（对应后端 GenderEnum） */
export type GenderType = 'FEMALE' | 'MALE' | 'OTHER';

/** 排序方向（对应后端 OrderEnum） */
export type OrderDirection = 'ASC' | 'DESC';

/** 删除标记（对应后端 DeletedEnum） */
export type DeletedFlag = 'N' | 'Y';

/** 下拉选项（/web-options 返回项） */
export interface WebOption {
  /** 选项值 */
  code: string;
  /** 选项名称 */
  name: string;
  ext?: null | Record<string, unknown>;
}

/** 限流时间单位（与后端 RateLimitRule.timeUnit 对应，常用单位优先） */
export type RateLimitTimeUnit =
  | 'Nanos'
  | 'Micros'
  | 'Millis'
  | 'Seconds'
  | 'Minutes'
  | 'Hours'
  | 'HalfDays'
  | 'Days'
  | 'Weeks'
  | 'Months'
  | 'Years'
  | 'Decades'
  | 'Centuries'
  | 'Millennia'
  | 'Eras'
  | 'Forever';

/** 限流规则（与后端 RateLimitRule 对应） */
export interface RateLimitRule {
  /** 允许次数 */
  permit?: number;
  /** 间隔数值 */
  interval?: number;
  /** 间隔单位 */
  timeUnit?: RateLimitTimeUnit;
}

/** 限流时间单位中文文案（供下拉选项与展示，仅保留限流常用单位） */
export const RATE_LIMIT_TIME_UNIT_OPTIONS: WebOption[] = [
  { code: 'Seconds', name: '秒' },
  { code: 'Minutes', name: '分钟' },
  { code: 'Hours', name: '小时' },
  { code: 'Days', name: '天' },
  { code: 'Weeks', name: '周' },
];

/** 限流时间单位中文映射（兜底展示，含未列入下拉的冷门单位） */
const RATE_LIMIT_TIME_UNIT_TEXT: Record<string, string> = {
  Nanos: '纳秒',
  Micros: '微秒',
  Millis: '毫秒',
  Seconds: '秒',
  Minutes: '分钟',
  Hours: '小时',
  HalfDays: '半天',
  Days: '天',
  Weeks: '周',
  Months: '月',
  Years: '年',
  Decades: '十年',
  Centuries: '世纪',
  Millennia: '千年',
  Eras: '纪元',
  Forever: '永久',
};

/** 限流时间单位中文文本（兜底，未知单位回退原值） */
export function rateLimitTimeUnitText(unit?: RateLimitTimeUnit): string {
  if (!unit) {
    return '';
  }
  return RATE_LIMIT_TIME_UNIT_TEXT[unit] ?? unit;
}

/**
 * 限流规则展示文案：每 <interval> <timeUnit> 允许 <permit> 次
 * @returns 无允许次数时返回空串（视为不限制）
 */
export function formatRateLimitRule(rule?: null | RateLimitRule): string {
  if (!rule || rule.permit === undefined || rule.permit === null) {
    return '';
  }
  const interval = rule.interval ?? 1;
  const unit = rateLimitTimeUnitText(rule.timeUnit);
  if (unit) {
    return `每 ${interval} ${unit} 允许 ${rule.permit} 次`;
  }
  return `允许 ${rule.permit} 次`;
}

/** web-options 响应体：key 为选项组名，如 { statuses: [...] } */
export type WebOptionGroup = Record<string, WebOption[]>;

/**
 * 统计分组字段（对应后端 StatReq.GroupField）
 * @description 后端将 List<String> groupByFields 升级为 List<GroupField>，
 * 支持按字段分组 + 可选自定义分组函数：
 * - field：分组字段（驼峰属性名或数据库列名，如 'status' / 'loginTime'）
 * - function：自定义分组函数，如 'date' → GROUP BY date(`create_time`)；
 *   多参数时用 %s 占位列名，如 "date_format(%s,'%Y-%m')"
 * - alias：返回值的 key，缺省取字段名（带函数时默认 函数_字段）
 */
export interface StatGroupField {
  /** 分组字段（驼峰属性名或数据库列名） */
  field: string;
  /**
   * 自定义分组函数，如 'date' → GROUP BY date(`create_time`)；
   * 多参数时用 %s 占位列名，如 "date_format(%s,'%Y-%m')"
   */
  'function'?: string;
  /** 返回值的 key，缺省取字段名（带函数时默认 函数_字段） */
  alias?: string;
}

/**
 * 后端公共枚举的内置字典（label 与 EnableEnum/GenderEnum/OrderEnum/DeletedEnum 一致）
 * 用于 web-options 不可用时的兜底，避免页面渲染无状态可依赖
 */
export const ENABLE_STATUS_OPTIONS: WebOption[] = [
  { code: 'ENABLE', name: '启用' },
  { code: 'DISABLE', name: '禁用' },
];

export const GENDER_OPTIONS: WebOption[] = [
  { code: 'FEMALE', name: '女' },
  { code: 'MALE', name: '男' },
  { code: 'OTHER', name: '其他' },
];

export const ORDER_OPTIONS: WebOption[] = [
  { code: 'DESC', name: '倒序' },
  { code: 'ASC', name: '升序' },
];

export const DELETED_OPTIONS: WebOption[] = [
  { code: 'Y', name: '已删除' },
  { code: 'N', name: '正常' },
];

/** 通用分页查询参数 */
export interface PageParams {
  /** 页码，从 1 开始 */
  page?: number;
  /** 每页条数 */
  pageSize?: number;
}

/** 通用分页响应（iam-server IPage*DTO 结构） */
export interface PageResult<T> {
  /** 当前页码 */
  current: number;
  /** 总页数 */
  pages: number;
  /** 当前页数据 */
  records: T[];
  /** 每页条数 */
  size: number;
  /** 总条数 */
  total: number;
}

/**
 * 通用新增/修改（upsert/save）请求参数基类
 * @description 各模块新增/修改请求参数应继承本接口，只允许业务字段 + 可选的 id：
 * - 严禁出现 creator/creatorId/createTime/modifier/modifierId/modifyTime/WebOperator
 *   等审计字段——后端从登录上下文统一注入，前端一律不传（团队约定）
 * - 修改（更新）时传 id，新增不传 id
 */
export interface BaseUpsertParams {
  /** 主键 ID：修改（更新）时必传，新增时不传 */
  id?: number;
}

/** iam-server 实体公共字段（各模块 DTO 继承） */
export interface BaseDTO {
  /** 创建人 */
  creator?: null | string;
  /** 创建人 ID */
  creatorId?: null | number;
  /** 创建时间 */
  createTime?: string;
  /** 扩展字段 */
  ext?: null | Record<string, unknown>;
  /** 功能标志 */
  feature?: number;
  /** 主键 ID */
  id: number;
  /** 修改人 */
  modifier?: null | string;
  /** 修改人 ID */
  modifierId?: null | number;
  /** 修改时间 */
  modifyTime?: string;
  /** 租户 ID */
  tenantId?: number;
}

/** web-options 请求缓存（key：请求路径） */
const webOptionsCache = new Map<string, Promise<WebOptionGroup>>();

/**
 * 获取并缓存 web-options 字典
 * @param path 资源路径，如 '/post/web-options'，同一路径全局只请求一次
 * @param loader 实际发起请求的函数
 */
export function cachedWebOptions(
  path: string,
  loader: () => Promise<WebOptionGroup>,
): Promise<WebOptionGroup> {
  const cached = webOptionsCache.get(path);
  if (cached) {
    return cached;
  }
  const promise = loader();
  webOptionsCache.set(path, promise);
  // 请求失败时移除缓存，保证下次调用可重新请求
  promise.catch(() => {
    webOptionsCache.delete(path);
  });
  return promise;
}
