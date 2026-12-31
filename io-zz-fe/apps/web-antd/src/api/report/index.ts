// 报表业务域（与 /report/** 页面一一对应，对接 report-server /api/report）
// 网关 /report/** 剥掉前缀后落到服务内路径：/datasource/**、/def/**、/designer/**
// 报表定义与数据源均为 upsert 语义：带 id 即更新、不带即新增；审计字段由后端注入，前端不传。

import type {
  BaseDTO,
  BaseUpsertParams,
  EnableStatus,
  PageParams,
  PageResult,
  WebOption,
} from '../common';

import { requestClient } from '#/api/request';

/* ============================ 报表数据源（datasource） ============================ */

/** 数据源类型（与后端 DataSourceType 枚举对应） */
export type ReportDataSourceType =
  | 'CLICKHOUSE'
  | 'MARIADB'
  | 'MYSQL'
  | 'ORACLE'
  | 'OTHER'
  | 'POSTGRESQL'
  | 'SQL_SERVER';

/** 报表数据源 DTO（密码不会返回） */
export interface ReportDataSourceDTO extends BaseDTO {
  /** 数据源编码（租户内唯一，SPL connect("code") 引用） */
  code?: string;
  /** 数据源名称 */
  name?: string;
  /** 数据库类型 */
  type?: ReportDataSourceType;
  /** 主机地址（OTHER 可为空） */
  host?: string;
  /** 端口，空则用类型默认端口 */
  port?: number;
  /** 数据库名（Oracle 为 service name） */
  databaseName?: string;
  /** 模式名 */
  schemaName?: string;
  /** 完整 JDBC URL */
  jdbcUrl?: string;
  /** 驱动类 */
  driverClass?: string;
  /** 数据库连接用户名（非平台账号） */
  username?: string;
  /** 连接测试语句 */
  testQuery?: string;
  /** 额外连接属性（JSON 文本） */
  params?: string;
  /** 说明 */
  description?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 显示顺序 */
  priority?: number;
}

/** 数据源列表查询条件（不分页） */
export interface ReportDataSourceListQuery {
  /** 数据源编码 */
  code?: string;
  /** 数据源类型 */
  type?: ReportDataSourceType;
  /** 状态 */
  status?: EnableStatus;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 数据源及其类型下拉选项（/datasource/web-options） */
export interface ReportDataSourceWebOptions {
  types: WebOption[];
  statuses: WebOption[];
}

/** 数据源列表（设计器选数据源） */
export async function getReportDataSourceListApi(
  params?: ReportDataSourceListQuery,
) {
  return requestClient.post<ReportDataSourceDTO[]>(
    '/report/datasource/list',
    params ?? {},
  );
}

/** 数据源类型/状态字典 */
export async function getReportDataSourceWebOptionsApi() {
  return requestClient.post<ReportDataSourceWebOptions>(
    '/report/datasource/web-options',
  );
}

/** 数据源分页查询条件 */
export interface ReportDataSourcePageQuery extends PageParams {
  /** 数据源编码（精确） */
  code?: string;
  /** 数据源名称（模糊） */
  nameLike?: string;
  /** 数据源类型 */
  type?: ReportDataSourceType;
  /** 状态 */
  status?: EnableStatus;
}

/** 新增/修改数据源参数 */
export interface ReportDataSourceUpsertParams extends BaseUpsertParams {
  /** 数据源编码（租户内唯一） */
  code: string;
  /** 数据源名称 */
  name: string;
  /** 数据库类型 */
  type: ReportDataSourceType;
  /** 主机地址（OTHER 可为空，直接用 jdbcUrl） */
  host?: string;
  /** 端口，空则用类型默认端口 */
  port?: number;
  /** 数据库名（Oracle 为 service name） */
  databaseName?: string;
  /** 模式名 */
  schemaName?: string;
  /** 完整 JDBC URL：填写后优先于 host/port/databaseName 拼接 */
  jdbcUrl?: string;
  /** 驱动类，空则用类型默认驱动 */
  driverClass?: string;
  /** 数据库连接用户名（非平台账号） */
  username?: string;
  /** 密码：留空表示不修改（新增时表示无密码） */
  password?: string;
  /** 连接测试语句，空则按类型默认 */
  testQuery?: string;
  /** 额外连接属性（JSON 文本） */
  params?: string;
  /** 说明 */
  description?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 显示顺序 */
  priority?: number;
  /** 需要显式置空的字段名（password 不允许） */
  updateNullFields?: string[];
}

/** 连接测试结果 */
export interface ReportDataSourceTestResult {
  success: boolean;
  message?: string;
  elapsedMillis?: number;
  productName?: string;
  productVersion?: string;
  /** 实际使用的 JDBC URL（已屏蔽 password 参数） */
  jdbcUrl?: string;
  driverClass?: string;
}

/**
 * 连接测试参数
 * @description 传 id 时以后端已保存配置为底，其余字段覆盖；
 * 密码留空表示沿用已保存数据源的密码
 */
export interface ReportDataSourceTestParams {
  id?: number;
  type?: ReportDataSourceType;
  host?: string;
  port?: number;
  databaseName?: string;
  jdbcUrl?: string;
  driverClass?: string;
  username?: string;
  password?: string;
  testQuery?: string;
}

/** 数据源分页查询 */
export async function getReportDataSourcePageApi(
  params: ReportDataSourcePageQuery,
) {
  return requestClient.post<PageResult<ReportDataSourceDTO>>(
    '/report/datasource/page',
    params,
  );
}

/** 数据源详情（不返回密码） */
export async function getReportDataSourceDetailApi(id: number) {
  return requestClient.post<ReportDataSourceDTO>('/report/datasource/detail', {
    id,
  });
}

/** 新增/修改数据源（幂等 upsert） */
export async function upsertReportDataSourceApi(
  params: ReportDataSourceUpsertParams,
) {
  return requestClient.post<{ dataSource: ReportDataSourceDTO }>(
    '/report/datasource/upsert',
    params,
  );
}

/** 数据源连接测试（支持已保存数据源与未保存表单） */
export async function testReportDataSourceApi(
  params: ReportDataSourceTestParams,
) {
  return requestClient.post<ReportDataSourceTestResult>(
    '/report/datasource/test-connection',
    params,
  );
}

/* ============================ 报表分类（category） ============================ */

/**
 * 报表分类（树形，运行时动态维护）
 * @description 对接 report-server /category/**：
 * - parentId 指向上级分类（根节点不传/为空），idPath 为祖先 id 链（分号分隔，不含自身）
 * - /tree 一次性返回全量树（children 递归嵌套，按 priority 排序）
 * - upsert 幂等：带 id 更新，不带 id 新增；编辑时可变更上级，后端负责防环与子树路径刷新
 */

/** 报表分类 DTO */
export interface ReportCategoryDTO extends BaseDTO {
  /** 分类编码（租户内唯一，新增可留空由后端生成） */
  code?: string;
  /** 分类名称 */
  name: string;
  /** 上级分类ID，null/undefined 表示顶级分类 */
  parentId?: null | number;
  /** 祖先 id 链（分号分隔，不含自身，根节点为空串） */
  idPath?: string;
  /** 显示顺序（升序） */
  priority?: number;
  /** 状态 */
  status?: EnableStatus;
  /** 子分类列表（tree 接口返回时递归填充） */
  children?: ReportCategoryDTO[];
}

/** 报表分类树节点 */
export type ReportCategoryTreeNode = ReportCategoryDTO;

/** 报表分类查询条件 */
export interface ReportCategoryQuery {
  /** 分类 ID */
  id?: number;
  /** 分类编码（精确） */
  code?: string;
  /** 分类名称（模糊，对应后端 ListReq.nameLike） */
  nameLike?: string;
  /** 上级分类ID（精确，查直属下级） */
  parentId?: number;
  /** 状态 */
  status?: EnableStatus;
  /** 树查询根节点父ID：不传由后端自动识别全部根节点 */
  rootId?: number;
  /** 查询行数上限（树查询后端默认 10000） */
  limitSize?: number;
}

/** 报表分类分页查询条件 */
export interface ReportCategoryPageQuery extends PageParams {
  /** 分类编码（精确） */
  code?: string;
  /** 分类名称（模糊，对应后端 ListReq.nameLike） */
  nameLike?: string;
  /** 上级分类ID */
  parentId?: number;
  /** 状态 */
  status?: EnableStatus;
}

/** 新增/修改报表分类参数（审计字段由后端注入） */
export interface ReportCategoryUpsertParams extends BaseUpsertParams {
  /** 分类编码（新增可留空由后端生成；创建后不可修改） */
  code?: string;
  /** 分类名称（必填） */
  name: string;
  /** 上级分类ID（不传表示顶级分类） */
  parentId?: number;
  /** 显示顺序（升序） */
  priority?: number;
  /** 状态 */
  status?: EnableStatus;
}

/** 报表分类分页查询 */
export async function getReportCategoryPageApi(
  params: ReportCategoryPageQuery,
) {
  return requestClient.post<PageResult<ReportCategoryDTO>>(
    '/report/category/page',
    params,
  );
}

/** 报表分类列表（不分页，表单下拉用） */
export async function getReportCategoryListApi(params?: ReportCategoryQuery) {
  return requestClient.post<ReportCategoryDTO[]>(
    '/report/category/list',
    params ?? {},
  );
}

/** 报表分类树（一次性返回全量树，children 递归嵌套） */
export async function getReportCategoryTreeApi(params?: ReportCategoryQuery) {
  return requestClient.post<ReportCategoryTreeNode[]>(
    '/report/category/tree',
    params ?? {},
  );
}

/** 报表分类详情 */
export async function getReportCategoryDetailApi(id: number) {
  return requestClient.post<ReportCategoryDTO>('/report/category/detail', {
    id,
  });
}

/** 新增/修改报表分类（幂等 upsert） */
export async function upsertReportCategoryApi(
  params: ReportCategoryUpsertParams,
) {
  return requestClient.post<{ category: ReportCategoryDTO }>(
    '/report/category/upsert',
    params,
  );
}

/** 报表分类字典（/category/web-options） */
export interface ReportCategoryWebOptions {
  statuses: WebOption[];
}

/** 分类状态兜底字典（web-options 不可用时使用） */
const REPORT_CATEGORY_STATUS_OPTIONS: WebOption[] = [
  { code: 'ENABLE', name: '启用' },
  { code: 'DISABLE', name: '禁用' },
];

/** 分类状态下拉选项（web-options，失败回退内置字典） */
export async function getReportCategoryStatusOptions(): Promise<WebOption[]> {
  try {
    const options = await requestClient.post<ReportCategoryWebOptions>(
      '/report/category/web-options',
      {},
    );
    return options.statuses?.length
      ? options.statuses
      : REPORT_CATEGORY_STATUS_OPTIONS;
  } catch {
    return REPORT_CATEGORY_STATUS_OPTIONS;
  }
}

/* ============================ 报表定义（def） ============================ */

/** 报表模式：列表 / 大屏（共用同一份 DSL） */
export type ReportMode = 'LIST' | 'SCREEN';

/** 字段聚合方式（与后端 ReportDsl.Agg 对应） */
export type ReportFieldAgg =
  | 'AVG'
  | 'COUNT'
  | 'COUNT_DISTINCT'
  | 'MAX'
  | 'MIN'
  | 'NONE'
  | 'SUM';

/** 过滤操作符（与后端 ReportDsl.Op 对应） */
export type ReportFilterOp =
  | 'BETWEEN'
  | 'EQ'
  | 'GE'
  | 'GT'
  | 'IN'
  | 'IS_NOT_NULL'
  | 'IS_NULL'
  | 'LE'
  | 'LIKE'
  | 'LT'
  | 'NE'
  | 'NOT_IN'
  | 'NOT_LIKE';

/** 排序方向 */
export type ReportOrderDirection = 'ASC' | 'DESC';

/** 字段角色：维度 / 度量 */
export type ReportFieldRole = 'DIMENSION' | 'MEASURE';

/** DSL 输出字段 */
export interface ReportDslField {
  /** 物理列名 */
  column: string;
  /** 输出别名，空则用 column */
  alias?: string;
  /** 展示名 */
  label?: string;
  /** 聚合方式，默认 NONE */
  agg?: ReportFieldAgg;
  /** 字段函数，在聚合之前作用于列 */
  fn?: ReportFieldFn;
  /** 维度/度量 */
  role?: ReportFieldRole;
}

/** 字段函数白名单（后端按数据源方言渲染，不接受任意 SQL 片段） */
export type ReportFieldFn =
  | 'ABS'
  | 'CEIL'
  | 'DATE'
  | 'DAY'
  | 'FLOOR'
  | 'HOUR'
  | 'LENGTH'
  | 'LOWER'
  | 'MINUTE'
  | 'MONTH'
  | 'ROUND'
  | 'SECOND'
  | 'TRIM'
  | 'UPPER'
  | 'WEEKDAY'
  | 'YEAR';

/** DSL 过滤条件 */
export interface ReportDslFilter {
  /** 列名（having 中为别名） */
  field: string;
  /** 操作符，默认 EQ */
  op?: ReportFilterOp;
  /** 字段函数，比较前作用于 field */
  fn?: ReportFieldFn;
  /** 静态值；IN/NOT_IN 传数组，BETWEEN 传 [起始, 结束] */
  value?: unknown;
  /** 运行时参数名，优先于 value */
  param?: string;
}

/** 条件组内逻辑连接词 */
export type ReportLogic = 'AND' | 'OR';

/** 条件组：组内按 logic 组合，可嵌套任意层级，negated 对整个组取反 */
export interface ReportDslConditionGroup {
  /** 组合方式，默认 AND */
  logic: ReportLogic;
  /** 是否对整个组取反（NOT） */
  negated?: boolean;
  /** 条件项，单条过滤条件与嵌套条件组二选一 */
  nodes: ReportDslConditionNode[];
}

/** 条件项：filter 与 group 必须且只能配置其一 */
export interface ReportDslConditionNode {
  filter?: ReportDslFilter;
  group?: ReportDslConditionGroup;
}

/** DSL 排序 */
export interface ReportDslOrderBy {
  /** 列名或别名 */
  field: string;
  /** 字段函数 */
  fn?: ReportFieldFn;
  /** 方向，默认 ASC */
  direction?: ReportOrderDirection;
}

/** DSL 分组字段 */
export interface ReportDslGroupBy {
  /** 列名或别名 */
  field: string;
  /** 字段函数 */
  fn?: ReportFieldFn;
}

/** 关联类型 */
export type ReportJoinType = 'INNER' | 'LEFT' | 'RIGHT';

/** 关联条件：left/right 均为字段引用，如 o.merchant_id / m.id */
export interface ReportDslOn {
  left: string;
  right: string;
}

/** 关联表 */
export interface ReportDslJoin {
  /** 关联类型，默认 INNER */
  type?: ReportJoinType;
  /** 关联表或视图名，允许 schema.table */
  table: string;
  /** 关联表别名，必填且在整条 SQL 内唯一 */
  alias: string;
  /** 关联条件，多个条件按 and 组合 */
  on: ReportDslOn[];
}

/** 大屏画布组件类型（图表类型均为 ECharts 实现，custom 为纯 option 自定义图表） */
export type ReportScreenComponentType =
  | 'bar'
  | 'custom'
  | 'funnel'
  | 'gauge'
  | 'heatmap'
  | 'line'
  | 'pie'
  | 'radar'
  | 'ring'
  | 'scatter'
  | 'stat'
  | 'table'
  | 'text';

/** 大屏画布组件（布局 + 数据映射 + 样式，均为前端配置项） */
export interface ReportScreenComponent {
  /** 组件标识（画布内唯一） */
  id: string;
  /** 组件类型 */
  type: ReportScreenComponentType;
  /** 组件名称（图层列表展示） */
  name: string;
  /** 左上角 X（设计画布坐标，单位 px） */
  x: number;
  /** 左上角 Y（设计画布坐标，单位 px） */
  y: number;
  /** 宽 */
  w: number;
  /** 高 */
  h: number;
  /** 绑定的数据集ID（report_dataset.id） */
  datasetId?: number;
  /** 维度字段（输出别名）：柱/线图 X 轴、饼图扇区名 */
  categoryField?: string;
  /** 指标字段（输出别名）：柱/线图系列值、饼图扇区值、指标卡主数值 */
  valueField?: string;
  /** 系列字段（输出别名）：按值拆成多条系列 */
  seriesField?: string;
  /** 图表标题 */
  title?: string;
  /** 文本内容（text 组件） */
  text?: string;
  /** 单位（指标卡 / 数值后缀） */
  unit?: string;
  /** 主色（图表配色主色） */
  color?: string;
  /** 是否显示图例 */
  showLegend?: boolean;
  /** 是否显示数值标签 */
  showLabel?: boolean;
  /** 折线图是否平滑 */
  smooth?: boolean;
  /**
   * 高级配置：ECharts option 片段（JSON 文本）
   * @description 设计器会把它深合并到自动生成的 option 上，用于覆盖或扩展任意 ECharts 能力；
   * custom 类型组件只有这份配置，完全由 option 驱动。
   */
  optionJson?: string;
}

/** 大屏画布配置（存于 report_def.view_config，后端只解析组件引用的 datasetId） */
export interface ReportScreenConfig {
  /** 设计宽度（默认 1920） */
  width: number;
  /** 设计高度（默认 1080） */
  height: number;
  /** 画布背景色 */
  background: string;
  /** 网格尺寸（拖拽吸附，0 表示不吸附） */
  gap?: number;
  /** 类目标题（顶部标题栏文本） */
  title?: string;
  /** 画布组件 */
  components: ReportScreenComponent[];
}

/** 列表列固定位置 */
export type ReportColumnFixed = 'left' | 'right';

/** 列表列合计方式（总计行 / 分组小计行对该列生效） */
export type ReportColumnSummary =
  | 'avg'
  | 'count'
  | 'max'
  | 'min'
  | 'none'
  | 'sum';

/** 条件格式比较操作符（与数据集 DSL 操作符对齐） */
export type ReportConditionOp =
  | 'BETWEEN'
  | 'EQ'
  | 'GE'
  | 'GT'
  | 'IN'
  | 'LE'
  | 'LT'
  | 'NE'
  | 'NOT_IN';

/** 条件格式单条规则（阈值着色，按顺序命中第一条即生效） */
export interface ReportColumnCondition {
  /** 比较操作符 */
  op: ReportConditionOp;
  /** 比较值：BETWEEN 传 [起始, 结束]，IN/NOT_IN 传数组，其余标量 */
  value?: unknown;
  /** 命中时单元格文本颜色（CSS 颜色值） */
  color?: string;
  /** 命中时单元格背景色（CSS 颜色值） */
  background?: string;
  /** 命中时替代原值显示的文本（可选） */
  text?: string;
}

/** 列表展示列配置（report_def.view_config，列表模式使用） */
export interface ReportListColumnConfig {
  /** 结果列名（数据集输出别名） */
  field: string;
  /** 显示名 */
  label?: string;
  /** 列宽 */
  width?: number;
  /** 是否允许列头点击排序（客户端排序） */
  sortable?: boolean;
  /** 是否允许列头筛选（按列去重值，客户端筛选） */
  filterable?: boolean;
  /** 列固定位置（左右冻结） */
  fixed?: ReportColumnFixed;
  /** 合计方式：总计行与分组小计行对该列聚合，none 表示不参与合计 */
  summary?: ReportColumnSummary;
  /** 条件格式规则（阈值着色，按顺序命中第一条） */
  conditions?: ReportColumnCondition[];
}

/** 列表展示配置 */
export interface ReportListViewConfig {
  /** 列配置，为空时按数据集字段顺序展示 */
  columns?: ReportListColumnConfig[];
  /** 分组小计字段（结果集中的维度列名）；设置后按该列值分组并在各组后插入小计行 */
  groupByField?: string;
  /** 分页每页条数（默认 20） */
  pageSize?: number;
}

/** 统一报表查询 DSL（后端翻译为 SPL 或预览 SQL） */
export interface ReportDsl {
  /** 数据源编码（报表执行必填；预览时由 dataSourceId 定位，可不传） */
  dataSource?: string;
  /** 表或视图名，允许 schema.table */
  table: string;
  /** 主表别名，空则不加别名；设置后字段可用 alias.column 引用 */
  alias?: string;
  /** 关联表，按顺序 join；字段可用关联表别名引用，如 m.name */
  joins?: ReportDslJoin[];
  /** 输出字段 */
  fields: ReportDslField[];
  /** where 条件组，可嵌套任意 AND / OR / NOT 组合 */
  where?: ReportDslConditionGroup;
  /** group by 字段，可带字段函数 */
  groupBy?: ReportDslGroupBy[];
  /** having 条件组，字段使用 select 里的别名 */
  having?: ReportDslConditionGroup;
  /** 排序 */
  orderBy?: ReportDslOrderBy[];
  /** 返回行数上限 */
  limit?: number;
}

/** 报表定义 DTO（报表只存展示配置，查询由数据集提供） */
export interface ReportDefDTO extends BaseDTO {
  /** 报表编码（租户内唯一） */
  code?: string;
  /** 报表名称 */
  name?: string;
  /** 报表分类ID（report_category.id，分类为动态维护的树形数据） */
  categoryId?: number;
  /** 报表模式 */
  mode?: ReportMode;
  /** 主数据集ID（report_dataset.id） */
  datasetId?: number;
  /** 展示配置（JSON 文本）：列表列配置 / 大屏画布布局 */
  viewConfig?: string;
  /** 说明 */
  description?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 显示顺序 */
  priority?: number;
}

/** 报表定义查询条件（分页） */
export interface ReportDefPageQuery extends PageParams {
  /** 编码（精确） */
  code?: string;
  /** 名称（模糊） */
  nameLike?: string;
  /** 分类ID */
  categoryId?: number;
  /** 主数据集ID */
  datasetId?: number;
  /** 状态 */
  status?: EnableStatus;
}

/** 报表定义列表查询条件（不分页） */
export interface ReportDefListQuery {
  code?: string;
  /** 分类ID */
  categoryId?: number;
  /** 主数据集ID */
  datasetId?: number;
  status?: EnableStatus;
  limitSize?: number;
}

/** 新增/修改报表定义参数 */
export interface ReportDefUpsertParams extends BaseUpsertParams {
  /** 报表编码 */
  code: string;
  /** 报表名称 */
  name: string;
  /** 报表分类ID（必填，需为已存在的分类） */
  categoryId: number;
  /** 报表模式 */
  mode?: ReportMode;
  /**
   * 主数据集ID：
   * - 列表报表必填（唯一数据集）；
   * - 大屏报表可空，数据由画布组件各自引用数据集（一张大屏可引用多个数据集）。
   */
  datasetId?: number;
  /** 展示配置：列表列配置 / 大屏画布布局，可传对象 */
  viewConfig?: ReportListViewConfig | ReportScreenConfig | string;
  /** 说明 */
  description?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 显示顺序 */
  priority?: number;
  /** 需要显式置空的字段名 */
  updateNullFields?: string[];
}

/** 结果集列元数据 */
export interface ReportResultColumn {
  /** 结果集列名（重名带后缀，作为行 Map 的 key） */
  name: string;
  /** 原始列标签 */
  label?: string;
  /** JDBC 类型名 */
  type?: string;
}

/** 报表执行/预览结果 */
export interface ReportResult {
  /** 报表编码 */
  code?: string;
  /** 报表名称 */
  name?: string;
  /** 报表模式 */
  mode?: ReportMode;
  /** 列元数据 */
  columns: ReportResultColumn[];
  /** 行数据（按列名索引） */
  rows: Record<string, unknown>[];
  /** 行数 */
  rowCount?: number;
  /** 耗时（毫秒） */
  elapsedMillis?: number;
}

/** 报表执行参数 */
export interface ReportExecuteParams {
  /** id / code 二选一 */
  id?: number;
  code?: string;
  /**
   * 数据集ID：大屏组件按自身数据集取数时传（必须被本报表引用）；
   * 不传则用报表的主数据集。
   */
  datasetId?: number;
  /** DSL 命名参数 */
  params?: Record<string, unknown>;
  /** 手写 SPL 的位置参数 */
  args?: unknown[];
  /** 最大返回行数 */
  limitSize?: number;
}

/** 报表定义分页查询 */
export async function getReportDefPageApi(params: ReportDefPageQuery) {
  return requestClient.post<PageResult<ReportDefDTO>>(
    '/report/def/page',
    params,
  );
}

/** 报表定义列表（不分页，设计器加载已有报表用） */
export async function getReportDefListApi(params?: ReportDefListQuery) {
  return requestClient.post<ReportDefDTO[]>('/report/def/list', params ?? {});
}

/** 报表定义详情 */
export async function getReportDefDetailApi(id: number) {
  return requestClient.post<ReportDefDTO>('/report/def/detail', { id });
}

/** 新增/修改报表定义（幂等 upsert） */
export async function upsertReportDefApi(params: ReportDefUpsertParams) {
  return requestClient.post<{ reportDef: ReportDefDTO }>(
    '/report/def/upsert',
    params,
  );
}

/** 执行报表（按已保存定义，只读） */
export async function executeReportApi(params: ReportExecuteParams) {
  return requestClient.post<ReportResult>('/report/def/execute', params);
}

/**
 * 异步导出列表报表
 * @description 提交 DTS 导出任务，立即返回 taskId；文件生成完成后到「下载中心」取。
 */
export async function exportReportAsyncApi(params: ReportExecuteParams) {
  return requestClient.post<{ taskId: number }>(
    '/report/def/export/async',
    params,
  );
}

/* ============================ 报表设计器（designer） ============================ */

/** 数据源表/视图元数据 */
export interface ReportTableMeta {
  /** 表名 */
  tableName: string;
  /** TABLE / VIEW */
  tableType?: string;
  /** 所属 schema */
  tableSchema?: string;
  /** 备注 */
  remarks?: string;
}

/** 数据源字段元数据 */
export interface ReportColumnMeta {
  /** 列名 */
  columnName: string;
  /** JDBC 类型名 */
  typeName?: string;
  /** 是否可空 */
  nullable?: boolean;
  /** 备注 */
  remarks?: string;
}

/** 设计器预览参数 */
export interface ReportPreviewParams {
  /** 数据源 ID */
  dataSourceId: number;
  /** 查询 DSL */
  dsl: ReportDsl;
  /** DSL 运行参数；未传值的参数条件预览时跳过 */
  params?: Record<string, unknown>;
  /** 预览行数，默认 100，最大 500 */
  limitSize?: number;
}

/** 数据源下的表/视图列表（设计器选表） */
export async function getReportDesignerTablesApi(dataSourceId: number) {
  return requestClient.post<ReportTableMeta[]>('/report/designer/tables', {
    dataSourceId,
  });
}

/** 指定表的字段列表（设计器选字段） */
export async function getReportDesignerColumnsApi(
  dataSourceId: number,
  table: string,
) {
  return requestClient.post<ReportColumnMeta[]>('/report/designer/columns', {
    dataSourceId,
    table,
  });
}

/** 按当前 DSL 实时预览数据（只读，不落库） */
export async function previewReportApi(params: ReportPreviewParams) {
  return requestClient.post<ReportResult>('/report/designer/preview', params);
}

/* ============================ 报表数据集（dataset） ============================ */

/**
 * 报表数据集：一份可复用的查询定义（DSL 或手写 SPL）。
 * @description 列表报表 = 数据集 + 列表展示配置；大屏的每个图表按 datasetId 引用数据集，
 * 因此同一份口径可在多个报表/多个图表间复用。
 */

/** 数据集 DTO */
export interface ReportDatasetDTO extends BaseDTO {
  /** 数据集编码（租户内唯一） */
  code?: string;
  /** 数据集名称 */
  name?: string;
  /** 数据集分类ID（复用报表分类树） */
  categoryId?: number;
  /** 数据源编码（report_datasource.code） */
  dataSource?: string;
  /** 查询 DSL（JSON 文本） */
  dsl?: string;
  /** 手写 SPL（DSL 为空时生效） */
  spl?: string;
  /** 参数定义（JSON 文本） */
  paramDef?: string;
  /** 说明 */
  description?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 显示顺序 */
  priority?: number;
}

/** 数据集查询条件（分页） */
export interface ReportDatasetPageQuery extends PageParams {
  /** 编码（精确） */
  code?: string;
  /** 名称（模糊） */
  nameLike?: string;
  /** 分类ID */
  categoryId?: number;
  /** 数据源编码 */
  dataSource?: string;
  /** 状态 */
  status?: EnableStatus;
}

/** 数据集列表查询条件（不分页，设计器选数据集） */
export interface ReportDatasetListQuery {
  code?: string;
  /** 分类ID */
  categoryId?: number;
  /** 数据源编码 */
  dataSource?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 返回条数上限 */
  limitSize?: number;
}

/** 新增/修改数据集参数 */
export interface ReportDatasetUpsertParams extends BaseUpsertParams {
  /** 数据集编码 */
  code: string;
  /** 数据集名称 */
  name: string;
  /** 数据集分类ID（必填，需为已存在的分类） */
  categoryId: number;
  /** 数据源编码（report_datasource.code） */
  dataSource: string;
  /** 查询 DSL：可传对象，后端统一序列化 */
  dsl?: ReportDsl | string;
  /** 手写 SPL（dsl 为空时生效） */
  spl?: string;
  /** 参数定义 */
  paramDef?: string;
  /** 说明 */
  description?: string;
  /** 状态 */
  status?: EnableStatus;
  /** 显示顺序 */
  priority?: number;
  /** 需要显式置空的字段名 */
  updateNullFields?: string[];
}

/** 数据集执行参数 */
export interface ReportDatasetExecuteParams {
  /** id / code 二选一 */
  id?: number;
  code?: string;
  /** DSL 命名参数 */
  params?: Record<string, unknown>;
  /** 手写 SPL 的位置参数 */
  args?: unknown[];
  /** 最大返回行数 */
  limitSize?: number;
}

/** 数据集分页查询 */
export async function getReportDatasetPageApi(params: ReportDatasetPageQuery) {
  return requestClient.post<PageResult<ReportDatasetDTO>>(
    '/report/dataset/page',
    params,
  );
}

/** 数据集列表（不分页，报表/大屏选数据集） */
export async function getReportDatasetListApi(params?: ReportDatasetListQuery) {
  return requestClient.post<ReportDatasetDTO[]>(
    '/report/dataset/list',
    params ?? {},
  );
}

/** 数据集详情 */
export async function getReportDatasetDetailApi(id: number) {
  return requestClient.post<ReportDatasetDTO>('/report/dataset/detail', {
    id,
  });
}

/** 新增/修改数据集（幂等 upsert） */
export async function upsertReportDatasetApi(
  params: ReportDatasetUpsertParams,
) {
  return requestClient.post<{ dataset: ReportDatasetDTO }>(
    '/report/dataset/upsert',
    params,
  );
}

/** 执行数据集（按已保存定义，只读） */
export async function executeReportDatasetApi(
  params: ReportDatasetExecuteParams,
) {
  return requestClient.post<ReportResult>('/report/dataset/execute', params);
}
