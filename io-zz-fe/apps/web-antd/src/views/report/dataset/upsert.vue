<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  ReportCategoryTreeNode,
  ReportColumnMeta,
  ReportDataSourceDTO,
  ReportDsl,
  ReportDslConditionGroup,
  ReportDslConditionNode,
  ReportDslFilter,
  ReportFieldAgg,
  ReportFieldFn,
  ReportFilterOp,
  ReportJoinType,
  ReportLogic,
  ReportOrderDirection,
  ReportPreviewParams,
  ReportResult,
  ReportTableMeta,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Button,
  Checkbox,
  Empty,
  Form,
  Input,
  InputNumber,
  message,
  Modal,
  Select,
  Spin,
  Table,
  TabPane,
  Tabs,
  Tag,
  TreeSelect,
} from 'ant-design-vue';

import {
  getReportCategoryTreeApi,
  getReportDatasetDetailApi,
  getReportDataSourceListApi,
  getReportDesignerColumnsApi,
  getReportDesignerTablesApi,
  previewReportApi,
  upsertReportDatasetApi,
} from '#/api';

import {
  AGG_OPTIONS,
  DIRECTION_OPTIONS,
  filterValuePlaceholder,
  FN_OPTIONS,
  JOIN_TYPE_OPTIONS,
  LOGIC_OPTIONS,
  OP_OPTIONS,
  outputAliasOf,
  splitValues,
  VALUE_LESS_OPS,
} from '../designer/constants';

/** 编辑时的数据集 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 过滤条件编辑态：单条条件，value 统一按逗号分隔的文本维护 */
interface FilterCondition {
  key: number;
  type: 'filter';
  field?: string;
  op: ReportFilterOp;
  /** 字段函数，比较前作用于 field */
  fn?: ReportFieldFn;
  value: string;
}

/** 过滤条件编辑态：条件组，可任意层级嵌套 */
interface FilterGroup {
  key: number;
  type: 'group';
  logic: ReportLogic;
  negated: boolean;
  children: FilterNode[];
}

type FilterNode = FilterCondition | FilterGroup;

/** 排序条件行，多行按顺序组成 order by */
interface SortRow {
  key: number;
  field?: string;
  /** 字段函数 */
  fn?: ReportFieldFn;
  direction: ReportOrderDirection;
}

/** 关联表编辑态 */
interface JoinRow {
  key: number;
  type: ReportJoinType;
  table?: string;
  alias?: string;
  conditions: { left?: string; right?: string }[];
}

/** 字段来源（主表或关联表） */
interface SourceColumn extends ReportColumnMeta {
  /** 来源表别名，主表未配置别名时为空 */
  source: string;
  /** DSL 字段引用：alias.column 或 column */
  ref: string;
}

const loading = ref(false);
const loadingTables = ref(false);
const loadingColumns = ref(false);
const previewing = ref(false);
const saving = ref(false);

const dataSources = ref<ReportDataSourceDTO[]>([]);
const tables = ref<ReportTableMeta[]>([]);
const columns = ref<ReportColumnMeta[]>([]);

const form = reactive({
  id: undefined as number | undefined,
  code: '',
  name: '',
  /** 数据集分类ID（引用动态维护的分类树，必填） */
  categoryId: undefined as number | undefined,
  dataSourceId: undefined as number | undefined,
  table: undefined as string | undefined,
  /** 主表别名，跨表查询时用于引用主表字段 */
  alias: '',
  limit: 100,
});

/** 已选字段（按勾选顺序即输出顺序，存 alias.column 引用） */
const selectedColumns = ref<string[]>([]);
/** 每个字段的聚合方式，未配置视为 NONE */
const aggregateMap = ref<Record<string, ReportFieldAgg>>({});
/** 每个输出字段的字段函数，未配置表示直接取列值 */
const fnMap = ref<Record<string, ReportFieldFn>>({});
/** 每个输出字段的显示名，仅用于展示（预览/导出表头），不参与 SQL */
const fieldLabels = ref<Record<string, string>>({});
/** 分组字段（group by），为空表示明细报表 */
const groupFields = ref<string[]>([]);
/** 关联表配置 */
const joins = ref<JoinRow[]>([]);
/** 关联表字段，按 JoinRow.key 缓存 */
const joinColumns = ref<Record<number, ReportColumnMeta[]>>({});
/** 关联表配置弹窗 */
const joinModalOpen = ref(false);
/** 弹窗草稿：key 与已有行一致表示编辑，新 key 表示新增 */
const joinDraft = reactive<JoinRow>({ key: 0, type: 'LEFT', conditions: [{}] });
/** 弹窗内当前关联表的字段 */
const joinDraftColumns = ref<ReportColumnMeta[]>([]);
/** 编辑前的别名，确认时用于同步字段引用 */
const joinDraftOldAlias = ref('');
let nodeSeq = 0;
/** where 条件根组：始终存在，内部可嵌套任意层级的条件组 */
const filterRoot = ref<FilterGroup>(newGroup());
const sortRows = ref<SortRow[]>([]);
const previewResult = ref<ReportResult>();

let joinSeq = 0;
let sortSeq = 0;

const dataSourceOptions = computed(() =>
  dataSources.value.map((item) => ({
    label: `${item.name ?? item.code}（${item.code}）`,
    value: item.id,
  })),
);

/** 报表分类树 → TreeSelect 选项（分类为运行时动态维护的树形数据） */
interface CategoryTreeOption {
  label: string;
  value: number;
  children?: CategoryTreeOption[];
}

const categoryTree = ref<ReportCategoryTreeNode[]>([]);

function toCategoryOptions(
  nodes: ReportCategoryTreeNode[],
): CategoryTreeOption[] {
  return nodes.map((node) => ({
    label: node.name,
    value: node.id,
    children: node.children?.length
      ? toCategoryOptions(node.children)
      : undefined,
  }));
}

const categoryTreeOptions = computed(() =>
  toCategoryOptions(categoryTree.value),
);

const tableOptions = computed(() =>
  tables.value.map((item) => ({
    label:
      item.tableType === 'VIEW'
        ? `${item.tableName}（视图）`
        : (item.tableName as string),
    value: item.tableName,
  })),
);

/** 字段选择页签：主表 + 每个关联表各一个 */
interface FieldTab {
  key: string;
  label: string;
  columns: SourceColumn[];
}

const BASE_FIELD_TAB = '__base__';

function toSourceColumns(
  items: ReportColumnMeta[],
  alias: string,
): SourceColumn[] {
  return items.map((item) => ({
    ...item,
    source: alias,
    ref: alias ? `${alias}.${item.columnName}` : item.columnName,
  }));
}

const fieldTabs = computed<FieldTab[]>(() => {
  const tabs: FieldTab[] = [
    {
      key: BASE_FIELD_TAB,
      label: form.table ?? '主表',
      columns: toSourceColumns(columns.value, form.alias.trim()),
    },
  ];
  for (const join of joins.value) {
    const alias = join.alias?.trim();
    if (!alias) {
      continue;
    }
    tabs.push({
      key: String(join.key),
      label:
        join.table && alias !== join.table
          ? `${join.table}（${alias}）`
          : (join.table ?? alias),
      columns: toSourceColumns(joinColumns.value[join.key] ?? [], alias),
    });
  }
  return tabs;
});

/** 当前展示的字段页签，关联表被删除时回退到主表 */
const activeFieldTab = ref(BASE_FIELD_TAB);
watch(fieldTabs, (tabs) => {
  if (!tabs.some((tab) => tab.key === activeFieldTab.value)) {
    activeFieldTab.value = tabs[0]?.key ?? BASE_FIELD_TAB;
  }
});

/** 主表字段 + 关联表字段，字段引用统一为 alias.column */
const sourceColumns = computed<SourceColumn[]>(() =>
  fieldTabs.value.flatMap((tab) => tab.columns),
);

/** 过滤/排序字段选项：按来源表分组，跨表字段不再平铺混在一起 */
const fieldOptions = computed(() =>
  fieldTabs.value
    .filter((tab) => tab.columns.length > 0)
    .map((tab) => ({
      label: tab.label,
      options: tab.columns.map((item) => ({
        label: item.remarks ? `${item.ref}（${item.remarks}）` : item.ref,
        value: item.ref,
      })),
    })),
);

/**
 * 已选字段选项（分组字段多选用，已聚合字段不可再分组）。
 * 标签带上字段函数，明确分组实际按 DATE(col) 这类表达式进行。
 */
const selectedFieldOptions = computed(() =>
  selectedColumns.value
    .filter((column) => (aggregateMap.value[column] ?? 'NONE') === 'NONE')
    .map((column) => {
      const fn = fnMap.value[column];
      return {
        label: fn ? `${fn}(${column})` : column,
        value: column,
      };
    }),
);

/** 弹窗内关联条件左值：主表字段 + 其他已配置关联表字段（排除正在编辑的关联表） */
function draftLeftOptions() {
  const aliasSet = new Set<string>([form.alias.trim()]);
  for (const join of joins.value) {
    if (join.key === joinDraft.key) {
      continue;
    }
    const alias = join.alias?.trim();
    if (alias) {
      aliasSet.add(alias);
    }
  }
  return sourceColumns.value
    .filter((item) => aliasSet.has(item.source))
    .map((item) => ({ label: item.ref, value: item.ref }));
}

/** 弹窗内关联条件右值：当前关联表字段 */
function draftRightOptions() {
  const alias = joinDraft.alias?.trim();
  if (!alias) {
    return [];
  }
  return joinDraftColumns.value.map((item) => ({
    label: `${alias}.${item.columnName}`,
    value: `${alias}.${item.columnName}`,
  }));
}

const columnConfigs: TableColumnsType = [
  { dataIndex: 'ref', key: 'ref', title: '字段', width: 240 },
  { dataIndex: 'label', key: 'label', title: '显示名', width: 170 },
  { dataIndex: 'typeName', key: 'typeName', title: '类型', width: 120 },
  { dataIndex: 'nullable', key: 'nullable', title: '可空', width: 70 },
  { dataIndex: 'fn', key: 'fn', title: '函数', width: 150 },
  { dataIndex: 'agg', key: 'agg', title: '聚合', width: 150 },
  { dataIndex: 'remarks', key: 'remarks', title: '备注', ellipsis: true },
];

/** 勾选字段变化：同步清理已取消字段的聚合与分组配置 */
function handleFieldSelectionChange(keys: (number | string)[]) {
  selectedColumns.value = keys.map((key) => String(key));
  groupFields.value = groupFields.value.filter((column) =>
    selectedColumns.value.includes(column),
  );
  for (const column of Object.keys(aggregateMap.value)) {
    if (!selectedColumns.value.includes(column)) {
      delete aggregateMap.value[column];
    }
  }
  for (const column of Object.keys(fnMap.value)) {
    if (!selectedColumns.value.includes(column)) {
      delete fnMap.value[column];
    }
  }
  for (const column of Object.keys(fieldLabels.value)) {
    if (!selectedColumns.value.includes(column)) {
      delete fieldLabels.value[column];
    }
  }
  previewResult.value = undefined;
}

/** 设置输出字段的字段函数 */
function handleFnChange(column: string, fn?: ReportFieldFn) {
  if (fn) {
    fnMap.value[column] = fn;
  } else {
    delete fnMap.value[column];
  }
  previewResult.value = undefined;
}

/** 设置输出字段的显示名（仅影响表头展示，不改 SQL 列名） */
function handleLabelChange(column: string, label: string) {
  if (label.trim()) {
    fieldLabels.value[column] = label;
  } else {
    delete fieldLabels.value[column];
  }
  // 显示名只影响表头，预览数据仍有效，无需清空结果
}

/** 输出列名：按该字段配置的函数生成（与后端 Field.alias 约定一致） */
function aliasOf(column: string) {
  return outputAliasOf(column, fnMap.value[column]);
}

/** 设置字段聚合方式：聚合字段不能同时作为分组字段 */
function handleAggChange(column: string, agg: ReportFieldAgg) {
  aggregateMap.value[column] = agg;
  if (agg !== 'NONE') {
    groupFields.value = groupFields.value.filter((item) => item !== column);
  }
  previewResult.value = undefined;
}

function handleGroupChange() {
  previewResult.value = undefined;
}

/** 别名重命名后同步替换已选字段、聚合、过滤、分组、排序、关联条件中的引用 */
function renameRefs(oldAlias: string, newAlias: string) {
  if (!oldAlias || !newAlias || oldAlias === newAlias) {
    return;
  }
  const prefix = `${oldAlias}.`;
  const replace = (ref: string) =>
    ref.startsWith(prefix) ? `${newAlias}${ref.slice(oldAlias.length)}` : ref;

  selectedColumns.value = selectedColumns.value.map(replace);
  groupFields.value = groupFields.value.map(replace);
  const nextAgg: Record<string, ReportFieldAgg> = {};
  for (const [ref, agg] of Object.entries(aggregateMap.value)) {
    nextAgg[replace(ref)] = agg;
  }
  aggregateMap.value = nextAgg;
  const nextFn: Record<string, ReportFieldFn> = {};
  for (const [ref, fn] of Object.entries(fnMap.value)) {
    nextFn[replace(ref)] = fn;
  }
  fnMap.value = nextFn;
  const nextLabels: Record<string, string> = {};
  for (const [ref, label] of Object.entries(fieldLabels.value)) {
    nextLabels[replace(ref)] = label;
  }
  fieldLabels.value = nextLabels;
  eachFilterNode(filterRoot.value, (row) => {
    if (row.field) {
      row.field = replace(row.field);
    }
  });
  for (const join of joins.value) {
    for (const cond of join.conditions) {
      if (cond.left) {
        cond.left = replace(cond.left);
      }
      if (cond.right) {
        cond.right = replace(cond.right);
      }
    }
  }
  for (const row of sortRows.value) {
    if (row.field) {
      row.field = replace(row.field);
    }
  }
  previewResult.value = undefined;
}

/** 移除关联表时清理所有引用该别名的配置 */
function dropRefs(alias: string) {
  const prefix = `${alias}.`;
  const isRef = (ref: string) => ref.startsWith(prefix);

  selectedColumns.value = selectedColumns.value.filter((ref) => !isRef(ref));
  groupFields.value = groupFields.value.filter((ref) => !isRef(ref));
  for (const ref of Object.keys(aggregateMap.value)) {
    if (isRef(ref)) {
      delete aggregateMap.value[ref];
    }
  }
  for (const ref of Object.keys(fnMap.value)) {
    if (isRef(ref)) {
      delete fnMap.value[ref];
    }
  }
  for (const ref of Object.keys(fieldLabels.value)) {
    if (isRef(ref)) {
      delete fieldLabels.value[ref];
    }
  }
  // 移除引用该别名的条件行，条件组本身保留（可能还有其他来源的条件）
  const prune = (group: FilterGroup) => {
    group.children = group.children.filter((child) => {
      if (child.type === 'filter') {
        return !child.field || !isRef(child.field);
      }
      prune(child);
      return true;
    });
  };
  prune(filterRoot.value);
  for (const row of sortRows.value) {
    if (row.field && isRef(row.field)) {
      row.field = undefined;
    }
  }
  for (const join of joins.value) {
    for (const cond of join.conditions) {
      if (cond.left && isRef(cond.left)) {
        cond.left = undefined;
      }
      if (cond.right && isRef(cond.right)) {
        cond.right = undefined;
      }
    }
  }
  previewResult.value = undefined;
}

/** 关联表默认别名：表名最后一段，重名时追加序号（排除正在编辑的关联表） */
function nextJoinAlias(table: string) {
  const used = new Set<string>([form.alias.trim()]);
  for (const join of joins.value) {
    if (join.key !== joinDraft.key && join.alias?.trim()) {
      used.add(join.alias.trim());
    }
  }
  const base = table.split('.').pop() ?? table;
  let alias = base;
  let seq = 2;
  while (used.has(alias)) {
    alias = `${base}_${seq++}`;
  }
  return alias;
}

/** 打开关联表弹窗：不传 index 为新增，传入为编辑 */
function openJoinModal(index?: number) {
  if (!form.dataSourceId || !form.table) {
    message.warning('请先选择数据源与主表');
    return;
  }
  const join = index === undefined ? undefined : joins.value[index];
  joinDraft.key = join?.key ?? ++joinSeq;
  joinDraft.type = join?.type ?? 'LEFT';
  joinDraft.table = join?.table;
  joinDraft.alias = join?.alias;
  joinDraft.conditions = join
    ? join.conditions.map((cond) => ({ left: cond.left, right: cond.right }))
    : [{}];
  joinDraftColumns.value = join ? [...(joinColumns.value[join.key] ?? [])] : [];
  joinDraftOldAlias.value = join?.alias?.trim() ?? '';
  joinModalOpen.value = true;
}

/** 弹窗内别名失焦去空格 */
function handleDraftAliasBlur() {
  joinDraft.alias = joinDraft.alias?.trim() ?? '';
}

/** 弹窗内切换关联表：重置条件，别名重置为表名并加载字段 */
async function handleDraftTableChange(table?: string) {
  joinDraft.conditions = [{}];
  joinDraftColumns.value = [];
  if (!table || !form.dataSourceId) {
    return;
  }
  // 切表后别名同步为表名，避免沿用旧表别名造成引用歧义
  joinDraft.alias = nextJoinAlias(table);
  try {
    joinDraftColumns.value = await getReportDesignerColumnsApi(
      form.dataSourceId,
      table,
    );
  } catch {
    joinDraftColumns.value = [];
  }
}

function addDraftCondition() {
  joinDraft.conditions.push({});
}

function removeDraftCondition(index: number) {
  joinDraft.conditions.splice(index, 1);
}

/** 确认弹窗：校验后写回关联表配置 */
function confirmJoinModal() {
  if (!joinDraft.table) {
    message.warning('请选择关联表');
    return;
  }
  const alias = joinDraft.alias?.trim();
  if (!alias) {
    message.warning('请填写关联表别名');
    return;
  }
  if (
    joins.value.some(
      (join) => join.key !== joinDraft.key && join.alias?.trim() === alias,
    )
  ) {
    message.warning(`关联表别名重复：${alias}`);
    return;
  }
  const conditions = joinDraft.conditions.filter(
    (cond) => cond.left && cond.right,
  );
  if (conditions.length === 0) {
    message.warning('至少配置一个完整的关联条件');
    return;
  }

  const row: JoinRow = {
    key: joinDraft.key,
    type: joinDraft.type,
    table: joinDraft.table,
    alias,
    conditions,
  };
  const index = joins.value.findIndex((join) => join.key === row.key);
  if (index >= 0) {
    joins.value.splice(index, 1, row);
  } else {
    joins.value.push(row);
  }
  joinColumns.value[row.key] = [...joinDraftColumns.value];

  // 编辑时别名变更需同步已选字段、过滤等引用
  const oldAlias = joinDraftOldAlias.value;
  if (oldAlias && oldAlias !== alias) {
    renameRefs(oldAlias, alias);
  }
  joinDraftOldAlias.value = alias;
  joinModalOpen.value = false;
  previewResult.value = undefined;
}

function removeJoin(index: number) {
  const join = joins.value[index];
  if (!join) {
    return;
  }
  const alias = join.alias?.trim();
  if (alias) {
    dropRefs(alias);
  }
  delete joinColumns.value[join.key];
  joins.value.splice(index, 1);
  previewResult.value = undefined;
}

/** 关联表摘要：on a.col = b.col and ... */
function joinOnSummary(join: JoinRow) {
  const items = join.conditions
    .filter((cond) => cond.left && cond.right)
    .map((cond) => `${cond.left} = ${cond.right}`);
  return items.length > 0 ? items.join(' and ') : '未配置条件';
}

/** 主表别名输入：聚焦记录旧值，失焦时批量替换引用 */
const baseAliasEditing = ref('');

function handleBaseAliasFocus() {
  baseAliasEditing.value = form.alias.trim();
}

function handleBaseAliasBlur() {
  const oldAlias = baseAliasEditing.value;
  const newAlias = form.alias.trim();
  // 别名不允许清空，避免已有字段引用失效
  if (!newAlias) {
    form.alias = oldAlias;
    return;
  }
  form.alias = newAlias;
  renameRefs(oldAlias, newAlias);
}

const fieldRowSelection = computed(() => ({
  selectedRowKeys: selectedColumns.value,
  // 字段按表分页展示，保留其他页签已勾选的字段
  preserveSelectedRowKeys: true,
  onChange: handleFieldSelectionChange,
}));

/** 预览列名（输出别名，忽略大小写）→ 显示名，用于把表头替换成用户填写的显示名 */
const previewLabelByAlias = computed(() => {
  const map: Record<string, string> = {};
  for (const column of selectedColumns.value) {
    const label = fieldLabels.value[column]?.trim();
    if (label) {
      map[aliasOf(column).toLowerCase()] = label;
    }
  }
  return map;
});

const previewColumns = computed<TableColumnsType>(() =>
  (previewResult.value?.columns ?? []).map((column) => ({
    dataIndex: column.name,
    key: column.name,
    title:
      previewLabelByAlias.value[column.name.toLowerCase()] ??
      (column.label || column.name),
    ellipsis: true,
    width: 160,
  })),
);

const previewRows = computed(() =>
  (previewResult.value?.rows ?? []).map((row, index) => ({
    __key: index,
    ...row,
  })),
);

/** 重置为新增默认值（保留已加载的数据源列表） */
function resetDesigner() {
  form.id = undefined;
  form.code = '';
  form.name = '';
  form.categoryId = undefined;
  form.dataSourceId = undefined;
  form.table = undefined;
  form.alias = '';
  form.limit = 100;
  tables.value = [];
  columns.value = [];
  selectedColumns.value = [];
  aggregateMap.value = {};
  fnMap.value = {};
  fieldLabels.value = {};
  groupFields.value = [];
  joins.value = [];
  joinColumns.value = {};
  filterRoot.value = newGroup();
  sortRows.value = [newSortRow()];
  previewResult.value = undefined;
}

async function loadDataSources() {
  dataSources.value = await getReportDataSourceListApi({ limitSize: 200 });
}

async function loadCategories() {
  categoryTree.value = await getReportCategoryTreeApi({ status: 'ENABLE' });
}

async function loadTables(dataSourceId: number) {
  loadingTables.value = true;
  try {
    tables.value = await getReportDesignerTablesApi(dataSourceId);
  } finally {
    loadingTables.value = false;
  }
}

async function loadColumns(dataSourceId: number, table: string) {
  loadingColumns.value = true;
  try {
    columns.value = await getReportDesignerColumnsApi(dataSourceId, table);
  } finally {
    loadingColumns.value = false;
  }
}

async function handleDataSourceChange(value?: number) {
  form.table = undefined;
  form.alias = '';
  tables.value = [];
  columns.value = [];
  selectedColumns.value = [];
  aggregateMap.value = {};
  fnMap.value = {};
  fieldLabels.value = {};
  groupFields.value = [];
  joins.value = [];
  joinColumns.value = {};
  filterRoot.value = newGroup();
  sortRows.value = [newSortRow()];
  previewResult.value = undefined;
  if (!value) {
    return;
  }
  await loadTables(value);
}

/** 仅刷新表列表，保留已选表与字段 */
async function handleRefreshTables() {
  if (!form.dataSourceId) {
    message.warning('请先选择数据源');
    return;
  }
  await loadTables(form.dataSourceId);
  message.success('表列表已刷新');
}

async function handleTableChange(value?: string) {
  form.table = value;
  // 主表默认别名取表名最后一段，便于跨表引用与关联条件配置
  form.alias = value ? (value.split('.').pop() ?? value) : '';
  columns.value = [];
  selectedColumns.value = [];
  aggregateMap.value = {};
  fnMap.value = {};
  fieldLabels.value = {};
  groupFields.value = [];
  joins.value = [];
  joinColumns.value = {};
  filterRoot.value = newGroup();
  sortRows.value = [newSortRow()];
  previewResult.value = undefined;
  if (!value || !form.dataSourceId) {
    return;
  }
  await loadColumns(form.dataSourceId, value);
  // 默认全选，便于直接预览（字段引用带主表别名）
  const alias = form.alias.trim();
  selectedColumns.value = columns.value.map((item) =>
    alias ? `${alias}.${item.columnName}` : item.columnName,
  );
}

function newGroup(logic: ReportLogic = 'AND', negated = false): FilterGroup {
  return { key: ++nodeSeq, type: 'group', logic, negated, children: [] };
}

function newFilterCondition(): FilterCondition {
  return {
    key: ++nodeSeq,
    type: 'filter',
    field: undefined,
    op: 'EQ',
    value: '',
  };
}

/** 按 key 在条件树中查找条件组 */
function findGroup(root: FilterGroup, key: number): FilterGroup | undefined {
  if (root.key === key) {
    return root;
  }
  for (const child of root.children) {
    if (child.type === 'group') {
      const found = findGroup(child, key);
      if (found) {
        return found;
      }
    }
  }
  return undefined;
}

/** 条件树扁平化为带缩进层级的行，组内非首行显示连接词 */
interface FlatFilterRow {
  node: FilterNode;
  depth: number;
  connector?: ReportLogic;
}

const flatFilterRows = computed<FlatFilterRow[]>(() => {
  const rows: FlatFilterRow[] = [];
  const walk = (group: FilterGroup, depth: number) => {
    group.children.forEach((node, index) => {
      rows.push({
        node,
        depth,
        connector: index === 0 ? undefined : group.logic,
      });
      if (node.type === 'group') {
        walk(node, depth + 1);
      }
    });
  };
  walk(filterRoot.value, 0);
  return rows;
});

// 条件树任意变更都让旧预览结果失效
watch(filterRoot, invalidatePreview, { deep: true });

function addFilterNode(groupKey: number) {
  findGroup(filterRoot.value, groupKey)?.children.push(newFilterCondition());
}

function addGroupNode(groupKey: number) {
  const parent = findGroup(filterRoot.value, groupKey);
  if (!parent) {
    return;
  }
  // 新组默认「或」并预置两条空条件，直观表达 (A OR B)
  const group = newGroup('OR');
  group.children.push(newFilterCondition(), newFilterCondition());
  parent.children.push(group);
}

function removeFilterNode(key: number) {
  const walk = (group: FilterGroup) => {
    const index = group.children.findIndex((node) => node.key === key);
    if (index >= 0) {
      group.children.splice(index, 1);
      return;
    }
    for (const child of group.children) {
      if (child.type === 'group') {
        walk(child);
      }
    }
  };
  walk(filterRoot.value);
}

/** 遍历条件树中所有单条条件 */
function eachFilterNode(
  group: FilterGroup,
  fn: (node: FilterCondition) => void,
) {
  for (const child of group.children) {
    if (child.type === 'filter') {
      fn(child);
    } else {
      eachFilterNode(child, fn);
    }
  }
}

/** 切换到为空/不为空时清空残留值，避免下次切换回来带上旧值 */
function handleFilterOpChange(node: FilterNode, op: ReportFilterOp) {
  if (node.type !== 'filter') {
    return;
  }
  node.op = op;
  if (VALUE_LESS_OPS.includes(op)) {
    node.value = '';
  }
}

function newSortRow(
  field?: string,
  direction: ReportOrderDirection = 'ASC',
): SortRow {
  return { key: ++sortSeq, field, direction };
}

function addSort() {
  sortRows.value.push(newSortRow());
  previewResult.value = undefined;
}

function removeSort(index: number) {
  sortRows.value.splice(index, 1);
  previewResult.value = undefined;
}

/** 过滤、排序等条件变化后旧预览结果失效 */
function invalidatePreview() {
  previewResult.value = undefined;
}

function filterValue(row: FilterCondition): unknown {
  const raw = row.value.trim();
  if (row.op === 'IN' || row.op === 'NOT_IN') {
    return splitValues(raw);
  }
  if (row.op === 'BETWEEN') {
    const [start, end] = splitValues(raw);
    return [start, end];
  }
  return raw;
}

/** 递归把编辑态条件树转换成 DSL 条件组，空组与不完整条件会被剔除 */
function buildFilterGroup(
  group: FilterGroup,
): ReportDslConditionGroup | undefined {
  const nodes: ReportDslConditionNode[] = [];
  for (const child of group.children) {
    if (child.type === 'group') {
      const sub = buildFilterGroup(child);
      if (sub) {
        nodes.push({ group: sub });
      }
      continue;
    }
    if (!child.field) {
      continue;
    }
    if (!VALUE_LESS_OPS.includes(child.op) && !child.value.trim()) {
      continue;
    }
    const filter: ReportDslFilter = {
      field: child.field,
      op: child.op,
      ...(child.fn ? { fn: child.fn } : {}),
      value: filterValue(child),
    };
    nodes.push({ filter });
  }
  if (nodes.length === 0) {
    return undefined;
  }
  return {
    logic: group.logic,
    ...(group.negated ? { negated: true } : {}),
    nodes,
  };
}

function buildDsl(): ReportDsl {
  const baseAlias = form.alias.trim();
  const dsl: ReportDsl = {
    table: form.table as string,
    fields: selectedColumns.value.map((column) => {
      const agg = aggregateMap.value[column] ?? 'NONE';
      const fn = fnMap.value[column];
      const label = fieldLabels.value[column]?.trim();
      return {
        column,
        // 输出别名不允许带点；带函数时追加后缀避免与同列其它表达式重名
        alias: aliasOf(column),
        // 显示名仅作展示，SQL 列名仍用 alias
        ...(label ? { label } : {}),
        agg,
        ...(fn ? { fn } : {}),
        role: agg === 'NONE' ? 'DIMENSION' : 'MEASURE',
      };
    }),
  };

  if (baseAlias) {
    dsl.alias = baseAlias;
  }

  // 只提交配置完整的关联表（选了表、别名，且至少一个完整关联条件）
  const dslJoins = joins.value
    .filter((join) => join.table && join.alias?.trim())
    .map((join) => ({
      type: join.type,
      table: join.table as string,
      alias: (join.alias as string).trim(),
      on: join.conditions
        .filter((cond) => cond.left && cond.right)
        .map((cond) => ({
          left: cond.left as string,
          right: cond.right as string,
        })),
    }))
    .filter((join) => join.on.length > 0);
  if (dslJoins.length > 0) {
    dsl.joins = dslJoins;
  }

  if (groupFields.value.length > 0) {
    // 分组函数跟随该输出字段的字段函数配置
    dsl.groupBy = groupFields.value.map((field) => ({
      field,
      ...(fnMap.value[field] ? { fn: fnMap.value[field] } : {}),
    }));
  }

  const where = buildFilterGroup(filterRoot.value);
  if (where) {
    dsl.where = where;
  }

  const dslOrderBy = sortRows.value
    .filter((row) => row.field)
    .map((row) => ({
      field: row.field as string,
      ...(row.fn ? { fn: row.fn } : {}),
      direction: row.direction,
    }));
  if (dslOrderBy.length > 0) {
    dsl.orderBy = dslOrderBy;
  }
  dsl.limit = form.limit;
  return dsl;
}

/** 过滤条件完整性校验：递归校验条件树，避免静默丢弃空值、残缺区间 */
function validateFilterGroup(group: FilterGroup, path: string): boolean {
  for (const [index, child] of group.children.entries()) {
    const label = `${path}${index + 1}`;
    if (child.type === 'group') {
      if (!validateFilterGroup(child, `${label}.`)) {
        return false;
      }
      continue;
    }
    if (!child.field) {
      if (child.value.trim()) {
        message.warning(`过滤条件 ${label} 未选择字段`);
        return false;
      }
      continue;
    }
    if (VALUE_LESS_OPS.includes(child.op)) {
      continue;
    }
    const values = splitValues(child.value);
    if (values.length === 0) {
      message.warning(`过滤条件 ${label} 未填写值`);
      return false;
    }
    if (child.op === 'BETWEEN' && values.length < 2) {
      message.warning(`过滤条件 ${label} 需要同时填写起始值与结束值`);
      return false;
    }
  }
  return true;
}

function validateFilters() {
  return validateFilterGroup(filterRoot.value, '');
}

/** 结构与选择校验：预览与保存共用 */
function validateStructure() {
  if (!form.dataSourceId) {
    message.warning('请先选择数据源');
    return false;
  }
  if (!form.table) {
    message.warning('请先选择表或视图');
    return false;
  }
  if (selectedColumns.value.length === 0) {
    message.warning('请至少选择一个字段');
    return false;
  }
  return true;
}

/**
 * 分组/聚合校验，保证生成的 SQL 合法：
 * - 设置了分组：未聚合的字段必须参与分组，否则 MySQL only_full_group_by 会报错
 * - 未设置分组：明细字段与聚合字段不能混用（整表汇总需全部字段都聚合）
 */
function validateGrouping() {
  const groupSet = new Set(groupFields.value);
  const aggOf = (column: string) => aggregateMap.value[column] ?? 'NONE';

  if (groupSet.size === 0) {
    const hasDetail = selectedColumns.value.some(
      (column) => aggOf(column) === 'NONE',
    );
    const hasAgg = selectedColumns.value.some(
      (column) => aggOf(column) !== 'NONE',
    );
    if (hasDetail && hasAgg) {
      message.warning('未设置分组时，聚合字段与明细字段不能混用');
      return false;
    }
    return true;
  }

  const invalid = selectedColumns.value.filter(
    (column) => aggOf(column) === 'NONE' && !groupSet.has(column),
  );
  if (invalid.length > 0) {
    message.warning(`字段 ${invalid.join('、')} 既未聚合也未参与分组`);
    return false;
  }
  return true;
}

/** 关联表校验：表、别名必填且全局唯一，每个关联表至少一个完整关联条件 */
function validateJoins() {
  const used = new Set<string>([form.alias.trim()]);
  for (let i = 0; i < joins.value.length; i++) {
    const join = joins.value[i] as JoinRow;
    if (!join.table) {
      message.warning(`第 ${i + 1} 个关联表未选择表`);
      return false;
    }
    const alias = join.alias?.trim();
    if (!alias) {
      message.warning(`第 ${i + 1} 个关联表未填写别名`);
      return false;
    }
    if (used.has(alias)) {
      message.warning(`关联表别名重复：${alias}`);
      return false;
    }
    used.add(alias);
    if (!join.conditions.some((cond) => cond.left && cond.right)) {
      message.warning(`关联表 ${alias} 至少配置一个完整的关联条件`);
      return false;
    }
  }
  return true;
}

async function handlePreview() {
  if (
    !validateStructure() ||
    !validateJoins() ||
    !validateGrouping() ||
    !validateFilters()
  ) {
    return;
  }
  previewing.value = true;
  try {
    const params: ReportPreviewParams = {
      dataSourceId: form.dataSourceId as number,
      dsl: buildDsl(),
      limitSize: form.limit,
    };
    previewResult.value = await previewReportApi(params);
    message.success(`预览完成，返回 ${previewResult.value.rowCount ?? 0} 行`);
  } finally {
    previewing.value = false;
  }
}

function parseDsl(raw?: string): ReportDsl | undefined {
  if (!raw) {
    return undefined;
  }
  try {
    return JSON.parse(raw) as ReportDsl;
  } catch {
    message.error('报表 DSL 解析失败，无法载入设计器');
    return undefined;
  }
}

function filterValueText(filter: ReportDslFilter) {
  if (Array.isArray(filter.value)) {
    return filter.value.join(', ');
  }
  return filter.value === undefined || filter.value === null
    ? ''
    : String(filter.value);
}

/** DSL 条件组 → 编辑态条件树（递归） */
function fromDslGroup(group?: ReportDslConditionGroup): FilterGroup {
  const result = newGroup(group?.logic ?? 'AND', group?.negated ?? false);
  result.children = (group?.nodes ?? []).flatMap((node): FilterNode[] => {
    if (node.group) {
      return [fromDslGroup(node.group)];
    }
    if (!node.filter) {
      return [];
    }
    const filter = node.filter;
    return [
      {
        key: ++nodeSeq,
        type: 'filter',
        field: filter.field,
        op: filter.op ?? 'EQ',
        fn: filter.fn,
        value: filterValueText(filter),
      },
    ];
  });
  return result;
}

/** 载入已有数据集：反填基本信息与查询配置 */
async function loadDataset(id: number) {
  const detail = await getReportDatasetDetailApi(id);
  form.id = detail.id;
  form.code = detail.code ?? '';
  form.name = detail.name ?? '';
  form.categoryId = detail.categoryId;

  const dsl = parseDsl(detail.dsl);
  if (!dsl) {
    message.warning('该数据集未配置查询 DSL（可能是手写 SPL），请重新选择表与字段');
    return;
  }

  form.table = dsl.table;
  // 旧报表没有别名时保持空，避免字段引用前缀与已保存 DSL 不一致
  form.alias = dsl.alias ?? '';
  form.limit = dsl.limit ?? 100;
  sortRows.value = (dsl.orderBy ?? []).map((order) => {
    const row = newSortRow(order.field, order.direction ?? 'ASC');
    row.fn = order.fn;
    return row;
  });
  if (sortRows.value.length === 0) {
    sortRows.value = [newSortRow()];
  }
  selectedColumns.value = (dsl.fields ?? []).map((field) => field.column);
  groupFields.value = (dsl.groupBy ?? []).map((item) => item.field);
  aggregateMap.value = Object.fromEntries(
    (dsl.fields ?? [])
      .filter((field) => field.agg && field.agg !== 'NONE')
      .map((field) => [field.column, field.agg as ReportFieldAgg]),
  );
  fnMap.value = Object.fromEntries(
    (dsl.fields ?? [])
      .filter((field) => field.fn)
      .map((field) => [field.column, field.fn as ReportFieldFn]),
  );
  fieldLabels.value = Object.fromEntries(
    (dsl.fields ?? [])
      .filter((field) => field.label)
      .map((field) => [field.column, field.label as string]),
  );

  // 关联表回填（字段元数据在数据源确定后加载）
  joins.value = (dsl.joins ?? []).map((join) => ({
    key: ++joinSeq,
    type: join.type ?? 'INNER',
    table: join.table,
    alias: join.alias,
    conditions: (join.on ?? []).map((on) => ({
      left: on.left,
      right: on.right,
    })),
  }));
  joinColumns.value = {};
  filterRoot.value = fromDslGroup(dsl.where);

  const dataSource = dataSources.value.find(
    (item) => item.code === dsl.dataSource,
  );
  if (!dataSource) {
    message.warning(
      `数据源「${dsl.dataSource ?? ''}」不存在或已停用，请重新选择数据源与表`,
    );
    return;
  }

  form.dataSourceId = dataSource.id;
  await loadTables(dataSource.id);
  await loadColumns(dataSource.id, dsl.table);
  for (const join of joins.value) {
    if (join.table) {
      joinColumns.value[join.key] = await getReportDesignerColumnsApi(
        dataSource.id,
        join.table,
      );
    }
  }
}

/** 数据集编码由系统生成：D + 时间戳 + 3 位随机数，避免并发新增时撞码 */
function nextDatasetCode() {
  const now = new Date();
  const pad = (value: number) => String(value).padStart(2, '0');
  const random = String(Math.floor(Math.random() * 1000)).padStart(3, '0');
  return (
    `D${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}` +
    `${pad(now.getHours())}${pad(now.getMinutes())}${pad(now.getSeconds())}${random}`
  );
}

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 * @returns 是否保存成功（校验失败或接口异常返回 false）
 */
async function submit(): Promise<boolean> {
  const name = form.name.trim();
  if (!name) {
    message.warning('请填写数据集名称');
    return false;
  }
  if (!form.categoryId) {
    message.warning('请选择数据集分类');
    return false;
  }
  if (
    !validateStructure() ||
    !validateJoins() ||
    !validateGrouping() ||
    !validateFilters()
  ) {
    return false;
  }
  const dataSourceCode = dataSources.value.find(
    (item) => item.id === form.dataSourceId,
  )?.code;
  if (!dataSourceCode) {
    message.warning('数据源编码为空，请先维护数据源');
    return false;
  }

  // 编码不再由用户填写：新增时生成，编辑时沿用已保存的值
  const code = form.code.trim() || nextDatasetCode();
  const isCreate = form.id === undefined;
  saving.value = true;
  try {
    const saved = await upsertReportDatasetApi({
      id: form.id,
      code,
      name,
      categoryId: form.categoryId,
      dataSource: dataSourceCode,
      dsl: { ...buildDsl(), dataSource: dataSourceCode },
    });
    // 回填生成的编码与 id，避免二次保存重复生成编码
    form.id = saved.dataset?.id ?? form.id;
    form.code = saved.dataset?.code ?? code;
    message.success(isCreate ? '新增成功' : '修改成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

/** 暴露给抽屉底栏：保存中状态 + 提交方法 */
defineExpose({ saving, submit });

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    try {
      await Promise.all([loadDataSources(), loadCategories()]);
      resetDesigner();
      if (id !== undefined && Number.isInteger(id) && id > 0) {
        await loadDataset(id);
      }
    } catch {
      message.error('报表详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);
</script>

<template>
  <Spin :spinning="loading">
    <div class="flex flex-col gap-5">
      <!-- 数据集信息 -->
      <section>
        <div class="mb-2 text-sm font-medium">数据集信息</div>
        <Form layout="inline" class="flex flex-wrap gap-3">
          <Form.Item label="数据集名称" required>
            <Input
              v-model:value="form.name"
              class="w-44"
              placeholder="数据集名称"
            />
          </Form.Item>
          <Form.Item label="分类" required>
            <!-- antd 对 Form.Item 内的选择器强制 width:100%，inline 布局下会被挤成竖排，故用内联宽度 -->
            <TreeSelect
              v-model:value="form.categoryId"
              placeholder="请选择分类"
              style="width: 220px"
              :dropdown-style="{
                minWidth: '220px',
                maxHeight: '320px',
                overflow: 'auto',
              }"
              :tree-data="categoryTreeOptions"
              tree-default-expand-all
            />
          </Form.Item>
        </Form>
      </section>

      <!-- 数据源与表 -->
      <section class="border-t border-muted pt-4">
        <div class="mb-2 text-sm font-medium">数据源与表</div>
          <Form layout="inline" class="flex flex-wrap gap-3">
            <Form.Item label="数据源" required>
              <!-- antd 对 Form.Item 内的 Select 强制 width:100%，用内联样式保证宽度，避免长名称被压缩显示不全 -->
              <Select
                v-model:value="form.dataSourceId"
                placeholder="请选择数据源"
                show-search
                style="width: 320px"
                :options="dataSourceOptions"
                @change="(value) => handleDataSourceChange(value as number)"
              />
            </Form.Item>
            <Form.Item label="表 / 视图" required>
              <Select
                v-model:value="form.table"
                allow-clear
                placeholder="请先选择数据源"
                show-search
                style="width: 320px"
                :loading="loadingTables"
                :options="tableOptions"
                @change="
                  (value) => handleTableChange(value as string | undefined)
                "
              />
            </Form.Item>
            <Form.Item label="主表别名">
              <Input
                v-model:value="form.alias"
                placeholder="如 o"
                style="width: 160px"
                @focus="handleBaseAliasFocus"
                @blur="handleBaseAliasBlur"
              />
            </Form.Item>
            <Form.Item>
              <Button :loading="loadingTables" @click="handleRefreshTables">
                刷新表
              </Button>
            </Form.Item>
          </Form>
        </section>

        <!-- 关联表 -->
        <section class="border-t border-muted pt-4">
          <div class="mb-2 flex items-center justify-between">
            <span class="text-sm font-medium">关联表（可选）</span>
            <Button size="small" @click="openJoinModal()">添加关联表</Button>
          </div>

          <div v-if="joins.length === 0" class="text-xs text-muted-foreground">
            未配置关联表时只查询主表；需要跨表查询请点击「添加关联表」在弹窗中配置
          </div>

          <div
            v-for="(join, index) in joins"
            :key="join.key"
            class="mb-2 flex flex-wrap items-center gap-2 rounded border border-muted px-3 py-2"
          >
            <Tag color="blue">{{ join.alias }}</Tag>
            <span class="text-sm">{{ join.table }}</span>
            <Tag>{{ join.type }} JOIN</Tag>
            <span
              class="min-w-0 flex-1 truncate text-xs text-muted-foreground"
              :title="joinOnSummary(join)"
            >
              on {{ joinOnSummary(join) }}
            </span>
            <Button size="small" type="link" @click="openJoinModal(index)">
              编辑
            </Button>
            <Button size="small" danger type="link" @click="removeJoin(index)">
              删除
            </Button>
          </div>
        </section>

        <!-- 字段选择 -->
        <section class="border-t border-muted pt-4">
          <div class="mb-2 text-sm font-medium">选择字段</div>
          <Tabs v-model:active-key="activeFieldTab" size="small" type="card">
            <TabPane v-for="tab in fieldTabs" :key="tab.key" :tab="tab.label">
              <Table
                row-key="ref"
                size="small"
                :columns="columnConfigs"
                :data-source="tab.columns"
                :loading="loadingColumns"
                :pagination="false"
                :row-selection="fieldRowSelection"
                :scroll="{ x: 1120, y: 260 }"
                :locale="{
                  emptyText: form.table ? '该表暂无字段' : '请先选择表或视图',
                }"
              >
                <template #bodyCell="{ column, record }">
                  <template v-if="column.key === 'nullable'">
                    {{ (record as SourceColumn).nullable ? '是' : '否' }}
                  </template>
                  <template v-if="column.key === 'label'">
                    <Input
                      :value="fieldLabels[(record as SourceColumn).ref]"
                      :disabled="
                        !selectedColumns.includes((record as SourceColumn).ref)
                      "
                      placeholder="默认同字段名"
                      size="small"
                      style="width: 100%"
                      @change="
                        (event) =>
                          handleLabelChange(
                            (record as SourceColumn).ref,
                            (event.target as HTMLInputElement).value,
                          )
                      "
                    />
                  </template>
                  <template v-if="column.key === 'fn'">
                    <Select
                      allow-clear
                      option-filter-prop="label"
                      placeholder="原值"
                      size="small"
                      style="width: 100%"
                      :options="FN_OPTIONS"
                      :value="fnMap[(record as SourceColumn).ref]"
                      :disabled="
                        !selectedColumns.includes((record as SourceColumn).ref)
                      "
                      @change="
                        (value) =>
                          handleFnChange(
                            (record as SourceColumn).ref,
                            value as ReportFieldFn | undefined,
                          )
                      "
                    />
                  </template>
                  <template v-if="column.key === 'agg'">
                    <Select
                      size="small"
                      style="width: 100%"
                      :value="
                        aggregateMap[(record as SourceColumn).ref] ?? 'NONE'
                      "
                      :options="AGG_OPTIONS"
                      :disabled="
                        !selectedColumns.includes((record as SourceColumn).ref)
                      "
                      @change="
                        (value) =>
                          handleAggChange(
                            (record as SourceColumn).ref,
                            value as ReportFieldAgg,
                          )
                      "
                    />
                  </template>
                </template>
              </Table>
            </TabPane>
          </Tabs>
          <div class="mt-2 text-xs text-muted-foreground">
            已选
            {{
              selectedColumns.length
            }}
            个字段，勾选顺序即输出顺序；「函数」在聚合之前作用于列，如
            create_time 选 DATE
            可按天输出；聚合字段需配合分组字段（或全部聚合）；「显示名」用于预览与执行结果的表头，不改变
            SQL 列名
          </div>
        </section>

        <!-- 过滤与排序 -->
        <section class="border-t border-muted pt-4">
          <div class="mb-3 text-sm font-medium">过滤与排序</div>
          <div class="flex flex-col gap-3">
            <!-- 过滤条件 -->
            <div class="rounded border border-muted p-3">
              <div class="mb-2 flex flex-wrap items-center gap-2">
                <span class="text-sm font-medium">过滤条件</span>
                <span class="text-xs text-muted-foreground">
                  条件组可嵌套；组内按「且 / 或」组合，勾选「取反」对整个组加
                  NOT；IN 与区间值用英文逗号分隔
                </span>
              </div>

              <!-- 根条件组 -->
              <div
                class="mb-2 flex flex-wrap items-center gap-2 rounded bg-muted/30 p-2"
              >
                <Tag color="blue">根条件组</Tag>
                <Select
                  v-model:value="filterRoot.logic"
                  class="w-28"
                  :options="LOGIC_OPTIONS"
                />
                <Checkbox v-model:checked="filterRoot.negated">
取反 NOT
</Checkbox>
                <Button size="small" @click="addFilterNode(filterRoot.key)">
                  + 条件
                </Button>
                <Button size="small" @click="addGroupNode(filterRoot.key)">
                  + 条件组
                </Button>
              </div>

              <div class="flex flex-col gap-2">
                <template v-for="row in flatFilterRows" :key="row.node.key">
                  <!-- 嵌套条件组 -->
                  <div
                    v-if="row.node.type === 'group'"
                    class="flex flex-wrap items-center gap-2 rounded border border-dashed border-muted bg-muted/20 p-2"
                    :style="{ marginLeft: `${row.depth * 20}px` }"
                  >
                    <span class="w-10 shrink-0 text-xs text-muted-foreground">
                      {{ row.connector ?? '·' }}
                    </span>
                    <Tag color="orange">条件组</Tag>
                    <Select
                      v-model:value="row.node.logic"
                      class="w-28"
                      :options="LOGIC_OPTIONS"
                    />
                    <Checkbox v-model:checked="row.node.negated">
                      取反 NOT
                    </Checkbox>
                    <Button size="small" @click="addFilterNode(row.node.key)">
                      + 条件
                    </Button>
                    <Button size="small" @click="addGroupNode(row.node.key)">
                      + 条件组
                    </Button>
                    <Button
                      danger
                      size="small"
                      @click="removeFilterNode(row.node.key)"
                    >
                      删除组
                    </Button>
                  </div>

                  <!-- 单条条件：一行一条，宽度自适应 -->
                  <div
                    v-else
                    class="flex items-center gap-2"
                    :style="{ paddingLeft: `${row.depth * 20}px` }"
                  >
                    <span class="w-10 shrink-0 text-xs text-muted-foreground">
                      {{
                        row.depth === 0 && !row.connector
                          ? 'WHERE'
                          : (row.connector ?? '·')
                      }}
                    </span>
                    <Select
                      v-model:value="row.node.field"
                      class="min-w-0 flex-1"
                      allow-clear
                      option-filter-prop="label"
                      placeholder="过滤字段"
                      show-search
                      :options="fieldOptions"
                    />
                    <Select
                      v-model:value="row.node.fn"
                      allow-clear
                      class="w-32 shrink-0"
                      option-filter-prop="label"
                      placeholder="函数"
                      :options="FN_OPTIONS"
                    />
                    <Select
                      :value="row.node.op"
                      class="w-44 shrink-0"
                      :options="OP_OPTIONS"
                      @change="
                        (value) =>
                          handleFilterOpChange(
                            row.node,
                            value as ReportFilterOp,
                          )
                      "
                    />
                    <Input
                      v-if="!VALUE_LESS_OPS.includes(row.node.op)"
                      v-model:value="row.node.value"
                      class="min-w-0 flex-1"
                      :placeholder="filterValuePlaceholder(row.node.op)"
                    />
                    <span
                      v-else
                      class="min-w-0 flex-1 text-xs text-muted-foreground"
                    >
                      该条件无需输入值
                    </span>
                    <Button
                      class="shrink-0"
                      danger
                      size="small"
                      @click="removeFilterNode(row.node.key)"
                    >
                      删除
                    </Button>
                  </div>
                </template>
              </div>
              <div
                v-if="flatFilterRows.length === 0"
                class="text-xs text-muted-foreground"
              >
                未配置过滤条件，查询全表数据
              </div>
            </div>

            <!-- 分组字段 -->
            <div
              class="flex flex-wrap items-center gap-2 rounded border border-muted p-3"
            >
              <span class="text-sm font-medium">分组字段</span>
              <Select
                v-model:value="groupFields"
                mode="multiple"
                allow-clear
                option-filter-prop="label"
                placeholder="选择分组字段（用于汇总统计）"
                show-search
                style="min-width: 320px; max-width: 560px"
                :max-tag-count="4"
                :options="selectedFieldOptions"
                @change="handleGroupChange"
              />
              <span class="text-xs text-muted-foreground">
                不选为明细报表；分组自动跟随字段「函数」配置（如 DATE
                即按天分组）
              </span>
            </div>

            <!-- 排序字段：多行按配置顺序组成 order by -->
            <div class="rounded border border-muted p-3">
              <div class="mb-2 flex flex-wrap items-center gap-2">
                <span class="text-sm font-medium">排序字段</span>
                <span class="text-xs text-muted-foreground">
                  按行顺序依次排序；未选字段的行会被忽略
                </span>
              </div>
              <div class="flex flex-col gap-2">
                <div
                  v-for="(row, index) in sortRows"
                  :key="row.key"
                  class="flex flex-wrap items-center gap-2"
                >
                  <span class="w-10 text-xs text-muted-foreground">
                    {{ index + 1 }}
                  </span>
                  <Select
                    v-model:value="row.field"
                    class="w-64"
                    allow-clear
                    option-filter-prop="label"
                    placeholder="排序字段"
                    show-search
                    :options="fieldOptions"
                    @change="invalidatePreview"
                  />
                  <Select
                    v-model:value="row.fn"
                    allow-clear
                    class="w-32"
                    option-filter-prop="label"
                    placeholder="函数"
                    :options="FN_OPTIONS"
                    @change="invalidatePreview"
                  />
                  <Select
                    v-model:value="row.direction"
                    class="w-28"
                    :options="DIRECTION_OPTIONS"
                    @change="invalidatePreview"
                  />
                  <Button danger size="small" @click="removeSort(index)">
                    删除
                  </Button>
                </div>
              </div>
              <div class="mt-2">
                <Button size="small" @click="addSort">添加排序字段</Button>
              </div>
            </div>

            <!-- 返回行数与预览 -->
            <div class="flex flex-wrap items-center gap-2">
              <span class="text-sm">返回行数：</span>
              <InputNumber
                v-model:value="form.limit"
                class="w-24"
                :min="1"
                :max="500"
              />
              <Button
                class="ml-2"
                type="primary"
                :loading="previewing"
                @click="handlePreview"
              >
                实时预览
              </Button>
            </div>
          </div>
        </section>

        <!-- 预览结果 -->
        <section class="border-t border-muted pt-4">
          <div class="mb-2 flex items-center justify-between">
            <span class="text-sm font-medium">预览结果</span>
            <span v-if="previewResult" class="text-xs text-muted-foreground">
              共 {{ previewResult.rowCount ?? 0 }} 行，耗时
              {{ previewResult.elapsedMillis ?? 0 }} ms
            </span>
          </div>
          <Table
            v-if="previewColumns.length > 0"
            row-key="__key"
            size="small"
            :columns="previewColumns"
            :data-source="previewRows"
            :loading="previewing"
            :pagination="{
              pageSize: 20,
              showSizeChanger: true,
              showTotal: (total: number) => `共 ${total} 行`,
            }"
            :scroll="{ x: 900, y: 240 }"
          />
        <Empty v-else description="配置字段与条件后点击「实时预览」" />
      </section>
    </div>
  </Spin>

  <!-- 关联表配置弹窗 -->
  <Modal
    v-model:open="joinModalOpen"
    cancel-text="取消"
    :mask-closable="false"
    ok-text="确定"
    title="配置关联表"
    width="760px"
    @ok="confirmJoinModal"
  >
    <Form layout="vertical">
      <Form.Item label="关联表 / 视图" required>
        <Select
          v-model:value="joinDraft.table"
          allow-clear
          placeholder="请选择关联表"
          show-search
          :options="tableOptions"
          @change="
            (value) => handleDraftTableChange(value as string | undefined)
          "
        />
      </Form.Item>
      <Form.Item label="别名" required>
        <Input
          v-model:value="joinDraft.alias"
          placeholder="用于字段引用，如 m"
          @blur="handleDraftAliasBlur"
        />
      </Form.Item>
      <Form.Item label="关联类型">
        <Select v-model:value="joinDraft.type" :options="JOIN_TYPE_OPTIONS" />
      </Form.Item>

      <div class="mb-2 text-sm">关联条件</div>
      <div
        v-for="(cond, condIndex) in joinDraft.conditions"
        :key="condIndex"
        class="mb-2 flex flex-wrap items-center gap-2"
      >
        <Select
          v-model:value="cond.left"
          allow-clear
          placeholder="主表 / 已关联表字段"
          show-search
          style="width: 260px"
          :options="draftLeftOptions()"
        />
        <span class="text-sm">=</span>
        <Select
          v-model:value="cond.right"
          allow-clear
          placeholder="关联表字段"
          show-search
          style="width: 260px"
          :options="draftRightOptions()"
        />
        <Button danger size="small" @click="removeDraftCondition(condIndex)">
          删除
        </Button>
      </div>
      <Button size="small" @click="addDraftCondition">添加关联条件</Button>
      <div class="mt-2 text-xs text-muted-foreground">
        条件按 AND 组合；先选择关联表并填写别名，右侧字段来自该关联表
      </div>
    </Form>
  </Modal>
</template>
