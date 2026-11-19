<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  MaterialAttachmentInput,
  MaterialAttrDTO,
  MaterialAttrValueInput,
  MaterialBarcodeInput,
  MaterialCategoryAttrInput,
  MaterialCategoryTreeNode,
  MaterialFileType,
  MaterialHazardLevel,
  MaterialType,
  MaterialUnitConversionInput,
  MaterialUpsertParams,
  OssUploadResp,
  UnitDTO,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Button,
  DatePicker,
  Divider,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  Switch,
  TabPane,
  Table,
  Tabs,
  TreeSelect,
} from 'ant-design-vue';

import {
  getMaterialAttrListApi,
  getMaterialBarcodeTypeOptions,
  getMaterialCategoryTreeApi,
  getMaterialDetailApi,
  getMaterialHazardLevelOptions,
  getMaterialStatusOptions,
  getMaterialTypeOptions,
  getUnitListApi,
  upsertMaterialApi,
} from '#/api';
import BackendUploader from '#/components/uploader/BackendUploader.vue';

/** 编辑时的物料 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 行内唯一 key（无后端 id 的新行用于表格定位） */
let rowSeq = 0;
function genKey() {
  rowSeq += 1;
  return `row-${Date.now()}-${rowSeq}`;
}

type BarcodeRow = MaterialBarcodeInput & { key: string };
type ConversionRow = MaterialUnitConversionInput & { key: string };
type AttachmentRow = MaterialAttachmentInput & { key: string };

/** 扩展属性录入行 */
interface AttrInputRow {
  attrId: number;
  value?: any;
}

/** 允许显式置空的实体属性（与后端 MATERIAL_NULLABLE_FIELDS 对齐） */
type NullableField =
  | 'categoryId'
  | 'height'
  | 'length'
  | 'shelfLifeDays'
  | 'volume'
  | 'weight'
  | 'width';

/** 当前是否为编辑模式 */
const isEdit = ref(false);
/** 详情回填/保存中标记 */
const loading = ref(false);
const saving = ref(false);
/** 子表 Tab：barcode / conversion / attr / attachment */
const activeTab = ref('barcode');
/** 附件上传面板是否展开（默认收起，避免表单过长） */
const uploaderOpen = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  baseUnitCode?: string;
  batchManaged: boolean;
  categoryId?: number;
  code?: string;
  expiryManaged: boolean;
  hazardLevel: MaterialHazardLevel;
  height?: number;
  id?: number;
  length?: number;
  materialType: MaterialType;
  name: string;
  shelfLifeDays?: number;
  source?: string;
  spec?: string;
  status: EnableStatus;
  version?: number;
  volume?: number;
  weight?: number;
  width?: number;
}>({
  name: '',
  code: undefined,
  spec: undefined,
  source: undefined,
  hazardLevel: 'NON_HAZARDOUS',
  materialType: 'FG',
  categoryId: undefined,
  baseUnitCode: undefined,
  length: undefined,
  width: undefined,
  height: undefined,
  volume: undefined,
  weight: undefined,
  shelfLifeDays: undefined,
  batchManaged: false,
  expiryManaged: false,
  status: 'ENABLE',
});

/** 编辑前的可空字段值（用于识别「清空」并生成 updateNullFields） */
const initialNullable = ref<Record<NullableField, number | undefined>>({
  categoryId: undefined,
  height: undefined,
  length: undefined,
  shelfLifeDays: undefined,
  volume: undefined,
  weight: undefined,
  width: undefined,
});
/** 编辑前的基础单位（变更时需先清空换算） */
const initialBaseUnitCode = ref<string>();

/** 子表数据 */
const barcodes = ref<BarcodeRow[]>([]);
const conversions = ref<ConversionRow[]>([]);
const attachments = ref<AttachmentRow[]>([]);
/** 扩展属性录入行（按当前分类适用范围生成） */
const attrInputs = ref<AttrInputRow[]>([]);
/** 已有的属性取值行 ID：attrId → 行 ID */
const attrRowIds = ref<Map<number, number>>(new Map());

/** 字典 */
const typeOptions = ref<WebOption[]>([]);
const hazardOptions = ref<WebOption[]>([]);
const barcodeTypeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
/** 分类树（含绑定属性） */
const categoryTree = ref<MaterialCategoryTreeNode[]>([]);
const treeLoading = ref(false);
/** 扩展属性定义 */
const attrList = ref<MaterialAttrDTO[]>([]);
/** 计量单位 */
const unitList = ref<UnitDTO[]>([]);
const unitLoading = ref(false);

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入物料名称', trigger: 'blur' }],
  materialType: [{ required: true, message: '请选择物料类型', trigger: 'change' }],
  hazardLevel: [{ required: true, message: '请选择危化等级', trigger: 'change' }],
  baseUnitCode: [
    { required: true, message: '请选择基础计量单位', trigger: 'change' },
  ],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** 分类树 → TreeSelect 数据 */
interface TreeSelectData {
  children?: TreeSelectData[];
  disabled?: boolean;
  title: string;
  value: number;
}

function toTreeSelectData(nodes: MaterialCategoryTreeNode[]): TreeSelectData[] {
  return nodes.map((node) => {
    const children = toTreeSelectData(node.children ?? []);
    return {
      children: children.length > 0 ? children : undefined,
      disabled: node.status === 'DISABLE',
      title: node.code ? `${node.name}（${node.code}）` : node.name,
      value: node.id,
    };
  });
}

const categoryTreeData = computed<TreeSelectData[]>(() =>
  toTreeSelectData(categoryTree.value),
);

/** 分类树扁平化（用于路径 / 绑定查询） */
const flatCategoryMap = computed(() => {
  const map = new Map<number, MaterialCategoryTreeNode>();
  const walk = (nodes: MaterialCategoryTreeNode[]) => {
    nodes.forEach((node) => {
      map.set(node.id, node);
      walk(node.children ?? []);
    });
  };
  walk(categoryTree.value);
  return map;
});

/** 分类 ID → 绑定属性列表；bound 为「被任一分类绑定过」的属性集合 */
const categoryBindingInfo = computed(() => {
  const map = new Map<number, MaterialCategoryAttrInput[]>();
  const bound = new Set<number>();
  const walk = (nodes: MaterialCategoryTreeNode[]) => {
    nodes.forEach((node) => {
      const list = node.attrs ?? [];
      map.set(node.id, list);
      list.forEach((item) => bound.add(item.attrId));
      walk(node.children ?? []);
    });
  };
  walk(categoryTree.value);
  return { bound, map };
});

/** 当前分类的祖先链（含自身，按由远到近排序） */
function categoryPathIds(categoryId?: number): number[] {
  if (categoryId === undefined || categoryId === null) {
    return [];
  }
  const node = flatCategoryMap.value.get(categoryId);
  if (!node) {
    return [];
  }
  if (node.idPath) {
    return node.idPath
      .split(';')
      .map((item) => Number(item))
      .filter((item) => Number.isInteger(item) && item > 0);
  }
  // 兜底：沿 parentId 向上回溯
  const ids: number[] = [];
  let current: MaterialCategoryTreeNode | undefined = node;
  while (current) {
    ids.unshift(current.id);
    current =
      current.parentId === undefined || current.parentId === null
        ? undefined
        : flatCategoryMap.value.get(current.parentId);
  }
  return ids;
}

/**
 * 当前分类下可用的扩展属性（与后端 resolveAttrScope 同口径）
 * @description 未被任何分类绑定的属性全局可用；绑定后在本分类及子树生效，
 * 路径上最近一级的绑定覆盖必填设置
 */
const attrScope = computed(() => {
  const result = new Map<number, { attr: MaterialAttrDTO; required: boolean }>();
  const pathIds = categoryPathIds(editForm.categoryId);
  const { bound, map } = categoryBindingInfo.value;
  attrList.value.forEach((attr) => {
    // 禁用属性不参与取值（后端会拒绝）
    if (attr.status === 'DISABLE') {
      return;
    }
    if (!bound.has(attr.id)) {
      result.set(attr.id, { attr, required: Boolean(attr.isRequired) });
      return;
    }
    let nearestIndex = -1;
    let nearestRequired: boolean | null | undefined;
    pathIds.forEach((categoryId, index) => {
      const binding = map.get(categoryId)?.find((item) => item.attrId === attr.id);
      if (binding && index > nearestIndex) {
        nearestIndex = index;
        nearestRequired = binding.isRequired;
      }
    });
    // 只绑定在其它分类：本分类不适用
    if (nearestIndex < 0) {
      return;
    }
    result.set(attr.id, {
      attr,
      required: nearestRequired ?? Boolean(attr.isRequired),
    });
  });
  return result;
});

/** 分类变化时重建属性录入行（保留仍在适用范围内的已填值） */
watch(
  attrScope,
  (scope) => {
    const existing = new Map(attrInputs.value.map((row) => [row.attrId, row.value]));
    attrInputs.value = [...scope.keys()].map((attrId) => ({
      attrId,
      value: existing.get(attrId),
    }));
  },
  { immediate: true },
);

/** 单位编码 → 单位定义 */
const unitMap = computed(() => {
  const map = new Map<string, UnitDTO>();
  unitList.value.forEach((item) => {
    if (item.code) {
      map.set(item.code, item);
    }
  });
  return map;
});

/** 基础单位定义 */
const baseUnit = computed(() =>
  editForm.baseUnitCode ? unitMap.value.get(editForm.baseUnitCode) : undefined,
);

/** 可选基础单位（启用的单位） */
const baseUnitOptions = computed(() =>
  unitList.value
    .filter((item) => item.status !== 'DISABLE')
    .map((item) => ({
      label: item.symbol ? `${item.name}（${item.code} / ${item.symbol}）` : `${item.name}（${item.code}）`,
      value: item.code as string,
    })),
);

/** 辅助单位候选：与基础单位同量纲、启用、且不等于基础单位 */
const conversionUnitOptions = computed(() => {
  const dimension = baseUnit.value?.dimension;
  return unitList.value
    .filter(
      (item) =>
        item.status !== 'DISABLE' &&
        item.code &&
        item.code !== editForm.baseUnitCode &&
        (!dimension || item.dimension === dimension),
    )
    .map((item) => ({
      label: item.symbol ? `${item.name}（${item.code} / ${item.symbol}）` : `${item.name}（${item.code}）`,
      value: item.code as string,
    }));
});

/** 条码单位候选：基础单位 + 已配置换算的辅助单位 */
const barcodeUnitOptions = computed(() => {
  const options = baseUnitOptions.value.filter(
    (item) => item.value === editForm.baseUnitCode,
  );
  conversions.value.forEach((row) => {
    if (!row.fromUnitCode) {
      return;
    }
    const unit = unitMap.value.get(row.fromUnitCode);
    const label = unit ? `${unit.name}（${unit.code}）` : row.fromUnitCode;
    if (!options.some((item) => item.value === row.fromUnitCode)) {
      options.push({ label, value: row.fromUnitCode });
    }
  });
  return options;
});

/** 表格列：条码 */
const barcodeColumns = [
  { key: 'code', title: '条码值', width: 200 },
  { key: 'type', title: '编码体系', width: 150 },
  { key: 'unitCode', title: '计量单位', width: 180 },
  { key: 'isPrimary', title: '主条码', width: 100 },
  { key: 'operation', title: '操作', width: 80 },
];

/** 表格列：单位换算 */
const conversionColumns = [
  { key: 'fromUnitCode', title: '辅助单位', width: 320 },
  { key: 'factor', title: '换算系数（= 基础单位数量）', minWidth: 240 },
  { key: 'operation', title: '操作', width: 80 },
];

/** 表格列：附件 */
const attachmentColumns = [
  { key: 'name', title: '附件名称', minWidth: 200 },
  { key: 'fileType', title: '类型', width: 130 },
  { key: 'url', title: '文件地址', minWidth: 240 },
  { key: 'priority', title: '顺序', width: 90 },
  { key: 'operation', title: '操作', width: 80 },
];

/** 附件文件类型选项 */
const fileTypeOptions = [
  { label: '图片', value: 'IMAGE' },
  { label: '视频', value: 'VIDEO' },
  { label: '文档', value: 'DOC' },
  { label: '其它', value: 'OTHER' },
];

/* ---------------- 属性取值辅助 ---------------- */

/** 属性类型（缺省按文本） */
function attrTypeOf(attr?: MaterialAttrDTO) {
  return attr?.type ?? 'INPUT';
}

/** 属性候选项 → Select 选项 */
function attrOptionsOf(attrId: number) {
  const attr = attrScope.value.get(attrId)?.attr;
  return (attr?.options ?? []).map((item) => ({
    label: item.label || item.value,
    value: item.value,
  }));
}

/** 多选属性值是否为字符串数组 */
function isMultiValue(value: unknown): value is string[] {
  return Array.isArray(value);
}

/** 属性值是否为空 */
function isAttrValueEmpty(value: unknown): boolean {
  if (value === undefined || value === null) {
    return true;
  }
  if (Array.isArray(value)) {
    return value.length === 0;
  }
  return String(value).trim() === '';
}

/** 属性值 → 提交给后端的业务原文 */
function toAttrValueText(attr: MaterialAttrDTO | undefined, value: unknown) {
  if (isAttrValueEmpty(value)) {
    return '';
  }
  if (attrTypeOf(attr) === 'MULTI_SELECT') {
    return JSON.stringify(isMultiValue(value) ? value : [String(value)]);
  }
  return String(value).trim();
}

/** 后端业务原文 → 表单值（多选解析 JSON 数组） */
function fromAttrValueText(attr: MaterialAttrDTO | undefined, text?: string) {
  if (!text) {
    return undefined;
  }
  if (attrTypeOf(attr) === 'MULTI_SELECT') {
    try {
      const parsed: unknown = JSON.parse(text);
      return Array.isArray(parsed) ? parsed.map((item) => String(item)) : [text];
    } catch {
      return [text];
    }
  }
  if (attrTypeOf(attr) === 'NUMBER') {
    const num = Number(text);
    return Number.isNaN(num) ? text : num;
  }
  return text;
}

/* ---------------- 子表行操作 ---------------- */

function addBarcode() {
  barcodes.value.push({
    key: genKey(),
    code: '',
    type: 'INTERNAL',
    unitCode: editForm.baseUnitCode,
    isPrimary: barcodes.value.length === 0,
  });
}

function removeBarcode(index: number) {
  barcodes.value.splice(index, 1);
}

/** 主条码互斥：勾选某行时清空其它行 */
function setPrimaryBarcode(index: number, checked: boolean) {
  barcodes.value.forEach((row, i) => {
    row.isPrimary = i === index ? checked : false;
  });
}

function addConversion() {
  conversions.value.push({
    key: genKey(),
    fromUnitCode: '',
    factor: 1,
  });
}

function removeConversion(index: number) {
  conversions.value.splice(index, 1);
}

function removeAttachment(index: number) {
  attachments.value.splice(index, 1);
}

function nextAttachmentPriority() {
  return (
    attachments.value.reduce((max, item) => Math.max(max, item.priority ?? 0), 0) + 1
  );
}

/* ---------------- 附件上传 ---------------- */

/** 待回填附件行所需的上传源文件（BackendUploader 按选择顺序逐个上传） */
const pendingFiles: File[] = [];

function captureFile(file: File) {
  pendingFiles.push(file);
  return true;
}

/** 源文件 → 附件类型 */
function guessFileType(file?: File): MaterialFileType {
  const mime = file?.type ?? '';
  if (mime.startsWith('image/')) return 'IMAGE';
  if (mime.startsWith('video/')) return 'VIDEO';
  if (/\.(pdf|docx?|xlsx?|pptx?|txt|csv)$/i.test(file?.name ?? '')) return 'DOC';
  return 'OTHER';
}

function handleAttachmentUploaded(resp: OssUploadResp) {
  const file = pendingFiles.shift();
  const url = resp.previewUrl || resp.url;
  if (!url) {
    message.warning('未获取到文件访问地址，请重新上传');
    return;
  }
  attachments.value.push({
    key: genKey(),
    name: file?.name || '未命名附件',
    fileType: guessFileType(file),
    url,
    priority: nextAttachmentPriority(),
  });
}

/* ---------------- 候选数据加载 ---------------- */

/**
 * 候选数据就绪标记
 * @description 分类树与属性定义任一加载失败时，属性适用范围无法准确推导，
 * 提交时不下发 attrValues（= 不修改），避免把已有取值误清空
 */
const attrCandidatesReady = reactive({ attrs: false, categories: false });

/** 分类树（需要绑定属性：随 tree 一次装配） */
async function loadCategoryTree() {
  treeLoading.value = true;
  try {
    categoryTree.value = await getMaterialCategoryTreeApi({
      limitSize: 2000,
      needAttrs: true,
    });
    attrCandidatesReady.categories = true;
  } catch {
    categoryTree.value = [];
    attrCandidatesReady.categories = false;
  } finally {
    treeLoading.value = false;
  }
}

/** 扩展属性定义 */
async function loadAttrs() {
  try {
    attrList.value = await getMaterialAttrListApi({ limitSize: 1000 });
    attrCandidatesReady.attrs = true;
  } catch {
    attrList.value = [];
    attrCandidatesReady.attrs = false;
  }
}

/** 计量单位 */
async function loadUnits() {
  unitLoading.value = true;
  try {
    unitList.value = await getUnitListApi({ limitSize: 1000 });
  } catch {
    unitList.value = [];
  } finally {
    unitLoading.value = false;
  }
}

/* ---------------- 表单回填 ---------------- */

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.version = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.spec = undefined;
  editForm.source = undefined;
  editForm.hazardLevel = 'NON_HAZARDOUS';
  editForm.materialType = 'FG';
  editForm.categoryId = undefined;
  editForm.baseUnitCode = undefined;
  editForm.length = undefined;
  editForm.width = undefined;
  editForm.height = undefined;
  editForm.volume = undefined;
  editForm.weight = undefined;
  editForm.shelfLifeDays = undefined;
  editForm.batchManaged = false;
  editForm.expiryManaged = false;
  editForm.status = 'ENABLE';
  initialNullable.value = {
    categoryId: undefined,
    height: undefined,
    length: undefined,
    shelfLifeDays: undefined,
    volume: undefined,
    weight: undefined,
    width: undefined,
  };
  initialBaseUnitCode.value = undefined;
  barcodes.value = [];
  conversions.value = [];
  attachments.value = [];
  attrInputs.value = [];
  attrRowIds.value = new Map();
  activeTab.value = 'barcode';
  uploaderOpen.value = false;
}

/** 详情是否加载成功（编辑态失败时禁止提交，避免把子表当成空集合清空） */
const detailReady = ref(true);

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    detailReady.value = true;
    // 候选数据并发加载：任一失败不阻塞主流程
    await Promise.all([loadCategoryTree(), loadAttrs(), loadUnits()]);
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail = await getMaterialDetailApi(id as number, {
        needBarcodes: true,
        needPrimaryBarcode: true,
        needAttrValues: true,
        needUnitConversions: true,
        needAttachments: true,
      });
      editForm.id = detail.id;
      editForm.version = detail.version;
      editForm.name = detail.name;
      editForm.code = detail.code || undefined;
      editForm.spec = detail.spec || undefined;
      editForm.source = detail.source || undefined;
      editForm.hazardLevel = detail.hazardLevel ?? 'NON_HAZARDOUS';
      editForm.materialType = detail.materialType ?? 'FG';
      editForm.categoryId = detail.categoryId ?? undefined;
      editForm.baseUnitCode = detail.baseUnitCode || undefined;
      editForm.length = detail.length ?? undefined;
      editForm.width = detail.width ?? undefined;
      editForm.height = detail.height ?? undefined;
      editForm.volume = detail.volume ?? undefined;
      editForm.weight = detail.weight ?? undefined;
      editForm.shelfLifeDays = detail.shelfLifeDays ?? undefined;
      editForm.batchManaged = Boolean(detail.batchManaged);
      editForm.expiryManaged = Boolean(detail.expiryManaged);
      editForm.status = detail.status ?? 'ENABLE';
      initialNullable.value = {
        categoryId: detail.categoryId ?? undefined,
        height: detail.height ?? undefined,
        length: detail.length ?? undefined,
        shelfLifeDays: detail.shelfLifeDays ?? undefined,
        volume: detail.volume ?? undefined,
        weight: detail.weight ?? undefined,
        width: detail.width ?? undefined,
      };
      initialBaseUnitCode.value = detail.baseUnitCode || undefined;

      barcodes.value = (detail.barcodes ?? []).map((item) => ({
        ...item,
        key: genKey(),
      }));
      conversions.value = (detail.unitConversions ?? []).map((item) => ({
        ...item,
        key: genKey(),
      }));
      attachments.value = (detail.attachments ?? []).map((item) => ({
        ...item,
        key: genKey(),
      }));
      const rowIds = new Map<number, number>();
      (detail.attrValues ?? []).forEach((item) => {
        if (item.id) {
          rowIds.set(item.attrId, item.id);
        }
      });
      attrRowIds.value = rowIds;
      // 分类变更触发的 scope 重建是异步的，先同步写入取值行，避免被空行覆盖
      attrInputs.value = (detail.attrValues ?? []).map((item) => {
        const attr = attrList.value.find((e) => e.id === item.attrId);
        return {
          attrId: item.attrId,
          value: fromAttrValueText(attr, item.attrValue),
        };
      });
    } catch {
      detailReady.value = false;
      message.error('物料详情加载失败，请关闭后重试');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMaterialTypeOptions().then((options) => {
  typeOptions.value = options;
});
getMaterialHazardLevelOptions().then((options) => {
  hazardOptions.value = options;
});
getMaterialBarcodeTypeOptions().then((options) => {
  barcodeTypeOptions.value = options;
});
getMaterialStatusOptions().then((options) => {
  statusOptions.value = options;
});

/* ---------------- 提交 ---------------- */

/** 组装可空数值字段并登记需要置空的属性名 */
function applyNullable(params: MaterialUpsertParams, field: NullableField) {
  const value = editForm[field];
  if (value === undefined || value === null || Number.isNaN(value)) {
    const initial = initialNullable.value[field];
    if (isEdit.value && initial !== undefined && initial !== null) {
      params.updateNullFields = [...(params.updateNullFields ?? []), field];
    }
    return;
  }
  params[field] = value;
}

/** 校验子表与属性取值，返回错误提示（空串表示通过） */
function validateBeforeSubmit(): string {
  if (editForm.expiryManaged && !editForm.shelfLifeDays) {
    return '开启效期管理时必须填写保质期（天）';
  }

  const codes = new Set<string>();
  let primaryCount = 0;
  for (const row of barcodes.value) {
    const code = row.code?.trim();
    if (!code) {
      continue;
    }
    if (codes.has(code)) {
      return `条码值[${code}]重复`;
    }
    codes.add(code);
    if (row.isPrimary) {
      primaryCount += 1;
    }
  }
  if (primaryCount > 1) {
    return '一个物料最多只能有一条主条码';
  }

  const conversionUnits = new Set<string>();
  for (const row of conversions.value) {
    if (!row.fromUnitCode) {
      return '请为每条换算行选择辅助单位';
    }
    if (conversionUnits.has(row.fromUnitCode)) {
      return `辅助单位[${row.fromUnitCode}]重复`;
    }
    conversionUnits.add(row.fromUnitCode);
    if (!(Number(row.factor) > 0)) {
      return '换算系数必须大于 0';
    }
  }
  if (
    isEdit.value &&
    initialBaseUnitCode.value &&
    editForm.baseUnitCode !== initialBaseUnitCode.value &&
    conversions.value.length > 0
  ) {
    return '物料已有单位换算，请先清空换算再修改基础计量单位';
  }

  // 候选数据未就绪时无法准确推导适用范围，跳过必填校验（由后端按库中存量值校验）
  if (attrCandidatesReady.attrs && attrCandidatesReady.categories) {
    const missing = attrInputs.value
      .filter((row) => {
        const item = attrScope.value.get(row.attrId);
        return item?.required && isAttrValueEmpty(row.value);
      })
      .map(
        (row) =>
          attrScope.value.get(row.attrId)?.attr.name ?? `属性#${row.attrId}`,
      );
    if (missing.length > 0) {
      return `以下扩展属性必填：${missing.join('、')}`;
    }
  }
  return '';
}

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 * @returns 是否保存成功（校验失败或接口异常返回 false）
 */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    // 表单校验未通过，阻止提交
    return false;
  }
  if (!detailReady.value) {
    message.error('物料详情未加载成功，请关闭抽屉后重试');
    return false;
  }
  const invalidMessage = validateBeforeSubmit();
  if (invalidMessage) {
    message.warning(invalidMessage);
    return false;
  }

  saving.value = true;
  try {
    const params: MaterialUpsertParams = {
      name: editForm.name.trim(),
      hazardLevel: editForm.hazardLevel,
      materialType: editForm.materialType,
      baseUnitCode: editForm.baseUnitCode,
      batchManaged: editForm.batchManaged,
      expiryManaged: editForm.expiryManaged,
      status: editForm.status,
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
      // 聚合乐观锁：更新必须回传详情拿到的版本号
      params.version = editForm.version;
    } else if (editForm.code?.trim()) {
      // 编码：仅新增且用户填写时透传（后端亦会自动生成）
      params.code = editForm.code.trim();
    }
    if (editForm.spec?.trim()) {
      params.spec = editForm.spec.trim();
    }
    if (editForm.source?.trim()) {
      params.source = editForm.source.trim();
    }
    // 可空字段：清空已有值时通过 updateNullFields 显式置空
    applyNullable(params, 'categoryId');
    applyNullable(params, 'length');
    applyNullable(params, 'width');
    applyNullable(params, 'height');
    applyNullable(params, 'volume');
    applyNullable(params, 'weight');
    applyNullable(params, 'shelfLifeDays');

    // 条码：全量覆盖
    params.barcodes = barcodes.value
      .filter((row) => row.code?.trim())
      .map((row) => ({
        ...(row.id ? { id: row.id } : {}),
        code: row.code.trim(),
        type: row.type,
        unitCode: row.unitCode || editForm.baseUnitCode,
        isPrimary: Boolean(row.isPrimary),
      }));

    // 单位换算：全量覆盖
    params.unitConversions = conversions.value.map((row) => ({
      ...(row.id ? { id: row.id } : {}),
      fromUnitCode: row.fromUnitCode,
      factor: Number(row.factor),
    }));

    // 附件：全量覆盖
    params.attachments = attachments.value
      .filter((row) => row.url)
      .map((row) => ({
        ...(row.id ? { id: row.id } : {}),
        name: row.name?.trim() || row.url,
        fileType: row.fileType ?? 'IMAGE',
        url: row.url,
        priority: row.priority ?? 0,
      }));

    // 扩展属性取值：全量覆盖，仅提交非空值；
    // 候选数据未就绪时不下发该字段（= 不修改），避免把库中已有取值误清空
    if (attrCandidatesReady.attrs && attrCandidatesReady.categories) {
      const attrValues: MaterialAttrValueInput[] = [];
      attrInputs.value.forEach((row) => {
        const item = attrScope.value.get(row.attrId);
        if (!item) {
          return;
        }
        const text = toAttrValueText(item.attr, row.value);
        if (!text) {
          return;
        }
        const rowId = attrRowIds.value.get(row.attrId);
        attrValues.push({
          ...(rowId ? { id: rowId } : {}),
          attrId: row.attrId,
          attrValue: text,
        });
      });
      params.attrValues = attrValues;
    }

    await upsertMaterialApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

/** 暴露给抽屉底栏：保存中状态 + 提交方法 */
defineExpose({ saving, submit });
</script>

<template>
  <Spin :spinning="loading">
    <Form
      ref="editFormRef"
      :label-col="{ span: 7 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 17 }"
    >
      <!-- 基本信息 -->
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">基本信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6">
        <Form.Item label="物料名称" name="name">
          <Input v-model:value="editForm.name" placeholder="请输入物料名称" />
        </Form.Item>
        <Form.Item label="物料编码" name="code">
          <Input
            v-model:value="editForm.code"
            :disabled="isEdit"
            placeholder="留空由系统生成（创建后不可修改）"
          />
        </Form.Item>
        <Form.Item label="规格型号" name="spec">
          <Input v-model:value="editForm.spec" placeholder="如 500ml / 10kg" />
        </Form.Item>
        <Form.Item label="来源" name="source">
          <Input v-model:value="editForm.source" placeholder="如 自产 / 外购" />
        </Form.Item>
        <Form.Item label="物料类型" name="materialType">
          <Select
            v-model:value="editForm.materialType"
            :options="
              typeOptions.map((item) => ({ label: item.name, value: item.code }))
            "
          />
        </Form.Item>
        <Form.Item label="所属分类" name="categoryId">
          <TreeSelect
            v-model:value="editForm.categoryId"
            allow-clear
            :loading="treeLoading"
            :not-found-content="treeLoading ? undefined : '未找到匹配的分类'"
            :tree-data="categoryTreeData"
            placeholder="请选择所属分类"
            show-search
            tree-default-expand-all
            tree-node-filter-prop="title"
          />
        </Form.Item>
        <Form.Item label="基础计量单位" name="baseUnitCode">
          <Select
            v-model:value="editForm.baseUnitCode"
            :loading="unitLoading"
            :options="baseUnitOptions"
            placeholder="请选择基础计量单位"
            show-search
            option-filter-prop="label"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="editForm.status"
            :options="
              statusOptions.map((item) => ({ label: item.name, value: item.code }))
            "
          />
        </Form.Item>
      </div>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 规格与管控 -->
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">规格与管控</span>
      </div>
      <div class="grid grid-cols-3 gap-x-6">
        <Form.Item label="长（mm）" name="length">
          <InputNumber
            v-model:value="editForm.length"
            class="w-full"
            :min="0"
            placeholder="长"
          />
        </Form.Item>
        <Form.Item label="宽（mm）" name="width">
          <InputNumber
            v-model:value="editForm.width"
            class="w-full"
            :min="0"
            placeholder="宽"
          />
        </Form.Item>
        <Form.Item label="高（mm）" name="height">
          <InputNumber
            v-model:value="editForm.height"
            class="w-full"
            :min="0"
            placeholder="高"
          />
        </Form.Item>
        <Form.Item label="体积（cm³）" name="volume">
          <InputNumber
            v-model:value="editForm.volume"
            class="w-full"
            :min="0"
            placeholder="独立维护，不由长宽高推导"
          />
        </Form.Item>
        <Form.Item label="重量（kg）" name="weight">
          <InputNumber
            v-model:value="editForm.weight"
            class="w-full"
            :min="0"
            placeholder="1 个基础单位净重"
          />
        </Form.Item>
        <Form.Item label="危化等级" name="hazardLevel">
          <Select
            v-model:value="editForm.hazardLevel"
            :options="
              hazardOptions.map((item) => ({ label: item.name, value: item.code }))
            "
          />
        </Form.Item>
        <Form.Item label="保质期（天）" name="shelfLifeDays">
          <InputNumber
            v-model:value="editForm.shelfLifeDays"
            class="w-full"
            :min="0"
            placeholder="不管理留空"
          />
        </Form.Item>
        <Form.Item label="批次管理" name="batchManaged">
          <Switch v-model:checked="editForm.batchManaged" />
        </Form.Item>
        <Form.Item label="效期管理" name="expiryManaged">
          <Switch v-model:checked="editForm.expiryManaged" />
        </Form.Item>
      </div>

      <Divider class="my-5" />

      <!-- 子表：条码 / 单位换算 / 扩展属性 / 附件 -->
      <Tabs v-model:active-key="activeTab" size="small">
        <TabPane key="barcode" tab="条码">
          <div class="mb-2 flex justify-end">
            <Button size="small" type="dashed" @click="addBarcode">+ 添加条码</Button>
          </div>
          <Table
            :columns="barcodeColumns"
            :data-source="barcodes"
            :pagination="false"
            row-key="key"
          >
            <template #bodyCell="{ column, record, index }">
              <template v-if="column.key === 'code'">
                <Input v-model:value="record.code" placeholder="条码值（必填）" />
              </template>
              <template v-if="column.key === 'type'">
                <Select
                  v-model:value="record.type"
                  :options="
                    barcodeTypeOptions.map((item) => ({
                      label: item.name,
                      value: item.code,
                    }))
                  "
                />
              </template>
              <template v-if="column.key === 'unitCode'">
                <Select
                  v-model:value="record.unitCode"
                  :options="barcodeUnitOptions"
                  placeholder="默认基础单位"
                  show-search
                  option-filter-prop="label"
                />
              </template>
              <template v-if="column.key === 'isPrimary'">
                <Switch
                  :checked="Boolean(record.isPrimary)"
                  size="small"
                  @change="(checked: any) => setPrimaryBarcode(index, Boolean(checked))"
                />
              </template>
              <template v-if="column.key === 'operation'">
                <Button size="small" type="link" danger @click="removeBarcode(index)">
                  删除
                </Button>
              </template>
            </template>
            <template #emptyText>
              <span class="text-xs text-muted-foreground">暂未维护条码</span>
            </template>
          </Table>
        </TabPane>

        <TabPane key="conversion" tab="单位换算">
          <div class="mb-2 flex justify-end">
            <Button
              size="small"
              type="dashed"
              :disabled="!editForm.baseUnitCode"
              @click="addConversion"
            >
              + 添加换算
            </Button>
          </div>
          <div v-if="!editForm.baseUnitCode" class="mb-2 text-xs text-text-tertiary">
            请先选择基础计量单位，再维护辅助单位换算。
          </div>
          <Table
            :columns="conversionColumns"
            :data-source="conversions"
            :pagination="false"
            row-key="key"
          >
            <template #bodyCell="{ column, record, index }">
              <template v-if="column.key === 'fromUnitCode'">
                <Select
                  v-model:value="record.fromUnitCode"
                  class="w-full"
                  :options="conversionUnitOptions"
                  placeholder="辅助单位（与基础单位同量纲）"
                  show-search
                  option-filter-prop="label"
                />
              </template>
              <template v-if="column.key === 'factor'">
                <div class="flex items-center gap-2">
                  <span class="shrink-0 text-xs text-muted-foreground">
                    1 {{ record.fromUnitCode || '辅助单位' }} =
                  </span>
                  <InputNumber
                    v-model:value="record.factor"
                    class="w-28"
                    :min="0"
                    :precision="6"
                  />
                  <span class="shrink-0 text-xs text-muted-foreground">
                    {{ editForm.baseUnitCode || '基础单位' }}
                  </span>
                </div>
              </template>
              <template v-if="column.key === 'operation'">
                <Button size="small" type="link" danger @click="removeConversion(index)">
                  删除
                </Button>
              </template>
            </template>
            <template #emptyText>
              <span class="text-xs text-muted-foreground">暂未维护单位换算</span>
            </template>
          </Table>
        </TabPane>

        <TabPane key="attr" tab="扩展属性">
          <div v-if="attrInputs.length" class="grid grid-cols-2 gap-x-6">
            <Form.Item
              v-for="row in attrInputs"
              :key="row.attrId"
              :required="attrScope.get(row.attrId)?.required"
            >
              <template #label>
                <span>
                  {{ attrScope.get(row.attrId)?.attr.name }}
                  <span v-if="attrScope.get(row.attrId)?.required" class="text-red-500">
                    *
                  </span>
                </span>
              </template>
              <Input
                v-if="attrTypeOf(attrScope.get(row.attrId)?.attr) === 'INPUT'"
                v-model:value="row.value"
                :placeholder="`请输入${attrScope.get(row.attrId)?.attr.name}`"
              />
              <Select
                v-else-if="attrTypeOf(attrScope.get(row.attrId)?.attr) === 'SELECT'"
                v-model:value="row.value"
                allow-clear
                :options="attrOptionsOf(row.attrId)"
                :placeholder="`请选择${attrScope.get(row.attrId)?.attr.name}`"
              />
              <Select
                v-else-if="attrTypeOf(attrScope.get(row.attrId)?.attr) === 'MULTI_SELECT'"
                v-model:value="row.value"
                allow-clear
                mode="multiple"
                :options="attrOptionsOf(row.attrId)"
                :placeholder="`请选择${attrScope.get(row.attrId)?.attr.name}`"
              />
              <InputNumber
                v-else-if="attrTypeOf(attrScope.get(row.attrId)?.attr) === 'NUMBER'"
                v-model:value="row.value"
                class="w-full"
                :placeholder="`请输入${attrScope.get(row.attrId)?.attr.name}`"
              />
              <DatePicker
                v-else-if="attrTypeOf(attrScope.get(row.attrId)?.attr) === 'DATE'"
                v-model:value="row.value"
                class="w-full"
                value-format="YYYY-MM-DD"
              />
              <Input v-else v-model:value="row.value" />
            </Form.Item>
          </div>
          <div v-else class="text-xs text-muted-foreground">
            当前分类下没有可用的扩展属性（可在「扩展属性」与「物料分类」中维护绑定关系）。
          </div>
        </TabPane>

        <TabPane key="attachment" tab="附件">
          <div class="mb-2 flex justify-end">
            <Button size="small" type="dashed" @click="uploaderOpen = !uploaderOpen">
              {{ uploaderOpen ? '收起上传' : '+ 上传附件' }}
            </Button>
          </div>
          <Table
            :columns="attachmentColumns"
            :data-source="attachments"
            :pagination="false"
            row-key="key"
          >
            <template #bodyCell="{ column, record, index }">
              <template v-if="column.key === 'name'">
                <Input v-model:value="record.name" placeholder="附件名称" />
              </template>
              <template v-if="column.key === 'fileType'">
                <Select v-model:value="record.fileType" :options="fileTypeOptions" />
              </template>
              <template v-if="column.key === 'url'">
                <a :href="record.url" class="break-all text-xs" target="_blank">
                  {{ record.url }}
                </a>
              </template>
              <template v-if="column.key === 'priority'">
                <InputNumber
                  v-model:value="record.priority"
                  class="w-20"
                  :min="0"
                />
              </template>
              <template v-if="column.key === 'operation'">
                <Button size="small" type="link" danger @click="removeAttachment(index)">
                  删除
                </Button>
              </template>
            </template>
            <template #emptyText>
              <span class="text-xs text-muted-foreground">暂未维护附件，点击右上角上传</span>
            </template>
          </Table>
          <div
            v-show="uploaderOpen"
            class="mt-3 rounded border border-dashed border-border bg-muted/20 p-3"
          >
            <BackendUploader
              allow-no-bucket
              biz-type="material-attachment"
              multiple
              :before-select="captureFile"
              @success="handleAttachmentUploaded"
            />
          </div>
        </TabPane>
      </Tabs>
    </Form>
  </Spin>
</template>
