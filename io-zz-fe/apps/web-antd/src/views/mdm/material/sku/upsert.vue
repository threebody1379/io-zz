<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  AttrValueType,
  BrandDTO,
  EnableStatus,
  MaterialDTO,
  MaterialType,
  OssUploadResp,
  SkuAttributeDTO,
  SkuAttachmentInput,
  SkuAttrValueInput,
  SkuCategoryTreeNode,
  SkuDeliveryMethod,
  SkuFileType,
  SkuUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Button,
  DatePicker,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  TabPane,
  Table,
  Tabs,
  TreeSelect,
} from 'ant-design-vue';

import {
  getBrandListApi,
  getMaterialListApi,
  getSkuAttributeListApi,
  getSkuCategoryTreeApi,
  getSkuDeliveryMethodOptions,
  getSkuDetailApi,
  getSkuMaterialTypeOptions,
  getSkuStatusOptions,
  upsertSkuApi,
} from '#/api';
import BackendUploader from '#/components/uploader/BackendUploader.vue';

/** 编辑时的 SKU ID，不传表示新增 */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);
const detailReady = ref(true);

const editFormRef = ref();
const editForm = reactive<{
  barcode?: string;
  brandId?: number;
  categoryId?: number;
  code?: string;
  deliverCode?: string;
  deliveryMethods?: SkuDeliveryMethod[];
  id?: number;
  image?: string;
  materialId?: number;
  name: string;
  price?: number;
  remark?: string;
  spec?: string;
  status?: EnableStatus;
  version?: number;
}>({
  id: undefined,
  code: undefined,
  name: '',
  materialId: undefined,
  categoryId: undefined,
  brandId: undefined,
  spec: undefined,
  barcode: undefined,
  image: undefined,
  price: undefined,
  deliveryMethods: undefined,
  deliverCode: undefined,
  remark: undefined,
  status: 'ENABLE',
  version: undefined,
});

/** 编辑前的值，用于识别显式清空 */
const originalNullable = reactive<{
  barcode?: string;
  brandId?: number;
  categoryId?: number;
  deliverCode?: string;
  image?: string;
  price?: number;
  remark?: string;
  spec?: string;
}>({
  barcode: undefined,
  brandId: undefined,
  categoryId: undefined,
  deliverCode: undefined,
  image: undefined,
  price: undefined,
  remark: undefined,
  spec: undefined,
});

/** 扩展属性录入行 */
interface AttrInputRow {
  attrId: number;
  value?: any;
}

const attrInputs = ref<AttrInputRow[]>([]);
/** 已有属性值行 ID：attrId → 行 ID */
const attrRowIds = ref<Map<number, number>>(new Map());
/** 属性定义就绪标记：加载失败时不下发 attrValues，避免误清空 */
const attrCandidatesReady = ref(false);

/** 附件行（key 仅用于表格渲染） */
type AttachmentRow = SkuAttachmentInput & { key: string };
let attachmentKeySeed = 0;
function genAttachmentKey() {
  return `attachment-${++attachmentKeySeed}`;
}

const attachments = ref<AttachmentRow[]>([]);
const uploaderOpen = ref(false);

const attachmentColumns = [
  { key: 'name', title: '附件名称', minWidth: 200 },
  { key: 'fileType', title: '类型', width: 130 },
  { key: 'url', title: '文件地址', minWidth: 240 },
  { key: 'priority', title: '顺序', width: 90 },
  { key: 'operation', title: '操作', width: 80 },
];

const fileTypeOptions = [
  { label: '图片', value: 'IMAGE' },
  { label: '视频', value: 'VIDEO' },
  { label: '文档', value: 'DOC' },
  { label: '其它', value: 'OTHER' },
];

const materials = ref<MaterialDTO[]>([]);
const categoryTree = ref<SkuCategoryTreeNode[]>([]);
const brandOptions = ref<BrandDTO[]>([]);
const attrList = ref<SkuAttributeDTO[]>([]);
const statusOptions = ref<WebOption[]>([]);
const materialTypeOptions = ref<WebOption[]>([]);
const deliveryMethodOptions = ref<WebOption[]>([]);

/** 当前物料类型（后端按物料同步，前端只读）；决定履约方式候选与交付物编码是否可填 */
const selectedMaterialType = computed<MaterialType | undefined>(() =>
  materials.value.find((item) => item.id === editForm.materialId)?.materialType,
);
const isVirtualMaterial = computed(() => selectedMaterialType.value === 'VIRTUAL');
const allowedDeliveryMethods = computed<SkuDeliveryMethod[]>(() =>
  isVirtualMaterial.value ? ['VIRTUAL'] : ['EXPRESS', 'PICKUP', 'VERIFY'],
);
const deliveryMethodCandidates = computed(() =>
  deliveryMethodOptions.value.filter(
    (item) =>
      !selectedMaterialType.value ||
      allowedDeliveryMethods.value.includes(item.code as SkuDeliveryMethod),
  ),
);

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入SKU名称', trigger: 'blur' }],
  materialId: [{ required: true, message: '请选择所属物料', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

interface TreeSelectData {
  children?: TreeSelectData[];
  disabled?: boolean;
  title: string;
  value: number;
}

function toTreeSelectData(nodes: SkuCategoryTreeNode[]): TreeSelectData[] {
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

const categoryTreeData = computed<TreeSelectData[]>(() => toTreeSelectData(categoryTree.value));

/** 与后端 resolveAttrScope 同口径：type=SKU 的属性全局可用，只过滤禁用项 */
const attrScope = computed(() => {
  const result = new Map<number, { attr: SkuAttributeDTO; required: boolean }>();
  attrList.value.forEach((attr) => {
    if (attr.status === 'DISABLE') return;
    result.set(attr.id, { attr, required: Boolean(attr.isRequired) });
  });
  return result;
});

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

function materialLabel(item: MaterialDTO) {
  return item.code ? `${item.code} ${item.name}` : item.name;
}

function findCategoryNode(nodes: SkuCategoryTreeNode[], id: number): boolean {
  for (const node of nodes) {
    if (node.id === id) return true;
    if (node.children?.length && findCategoryNode(node.children, id)) return true;
  }
  return false;
}

/* ---------------- 附件上传 ---------------- */

const pendingFiles: File[] = [];

function captureFile(file: File) {
  pendingFiles.push(file);
  return true;
}

function guessFileType(file?: File): SkuFileType {
  const mime = file?.type ?? '';
  if (mime.startsWith('image/')) return 'IMAGE';
  if (mime.startsWith('video/')) return 'VIDEO';
  if (/\.(pdf|docx?|xlsx?|pptx?|txt|csv)$/i.test(file?.name ?? '')) return 'DOC';
  return 'OTHER';
}

function nextAttachmentPriority() {
  let max = 0;
  for (const item of attachments.value) {
    max = Math.max(max, item.priority ?? 0);
  }
  return max + 1;
}

function removeAttachment(index: number) {
  attachments.value.splice(index, 1);
}

function handleAttachmentUploaded(resp: OssUploadResp) {
  const file = pendingFiles.shift();
  const url = resp.previewUrl || resp.url;
  if (!url) {
    message.warning('未获取到文件访问地址，请重新上传');
    return;
  }
  attachments.value.push({
    key: genAttachmentKey(),
    name: file?.name || '未命名附件',
    fileType: guessFileType(file),
    url,
    priority: nextAttachmentPriority(),
  });
}

/* ---------------- 属性取值辅助 ---------------- */

function attrTypeOf(attr?: SkuAttributeDTO): AttrValueType {
  return attr?.valueType ?? 'INPUT';
}

function attrOptionsOf(attrId: number) {
  const attr = attrScope.value.get(attrId)?.attr;
  return (attr?.options ?? []).map((item) => ({
    label: item.label || item.value,
    value: item.value,
  }));
}

function isAttrValueEmpty(value: unknown): boolean {
  if (value === undefined || value === null) return true;
  if (Array.isArray(value)) return value.length === 0;
  return String(value).trim() === '';
}

function toAttrValueText(attr: SkuAttributeDTO | undefined, value: unknown) {
  if (isAttrValueEmpty(value)) return '';
  if (attrTypeOf(attr) === 'MULTI_SELECT') {
    return JSON.stringify(Array.isArray(value) ? value.map(String) : [String(value)]);
  }
  return String(value).trim();
}

function fromAttrValueText(attr: SkuAttributeDTO | undefined, text?: string) {
  if (!text) return undefined;
  if (attrTypeOf(attr) === 'MULTI_SELECT') {
    try {
      const parsed: unknown = JSON.parse(text);
      return Array.isArray(parsed) ? parsed.map(String) : [text];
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

/* ---------------- 候选数据加载 ---------------- */

async function loadMaterials() {
  try {
    materials.value = (await getMaterialListApi({ status: 'ENABLE', limitSize: 1000 })) ?? [];
  } catch {
    materials.value = [];
  }
}

async function loadCategoryTree() {
  try {
    categoryTree.value = (await getSkuCategoryTreeApi({ limitSize: 2000 })) ?? [];
  } catch {
    categoryTree.value = [];
  }
}

async function loadBrands() {
  try {
    brandOptions.value = (await getBrandListApi({ status: 'ENABLE', limitSize: 1000 })) ?? [];
  } catch {
    brandOptions.value = [];
  }
}

async function loadAttrs() {
  try {
    attrList.value = (await getSkuAttributeListApi({ limitSize: 1000 })) ?? [];
    attrCandidatesReady.value = true;
  } catch {
    attrList.value = [];
    attrCandidatesReady.value = false;
  }
}

/** 新增时重置默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.code = undefined;
  editForm.name = '';
  editForm.materialId = undefined;
  editForm.categoryId = undefined;
  editForm.brandId = undefined;
  editForm.spec = undefined;
  editForm.barcode = undefined;
  editForm.image = undefined;
  editForm.price = undefined;
  editForm.deliveryMethods = undefined;
  editForm.deliverCode = undefined;
  editForm.remark = undefined;
  editForm.status = 'ENABLE';
  editForm.version = undefined;
  originalNullable.spec = undefined;
  originalNullable.barcode = undefined;
  originalNullable.image = undefined;
  originalNullable.price = undefined;
  originalNullable.deliverCode = undefined;
  originalNullable.remark = undefined;
  originalNullable.categoryId = undefined;
  originalNullable.brandId = undefined;
  attrRowIds.value = new Map();
  attrInputs.value = [];
  attachments.value = [];
  uploaderOpen.value = false;
  pendingFiles.length = 0;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    detailReady.value = true;
    await Promise.all([loadMaterials(), loadCategoryTree(), loadBrands(), loadAttrs()]);
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getSkuDetailApi(id as number, {
        needAttrValues: true,
        needAttachments: true,
      });
      editForm.id = detail.id;
      editForm.code = detail.code || undefined;
      editForm.name = detail.name;
      editForm.materialId = detail.materialId;
      editForm.categoryId = detail.categoryId ?? undefined;
      editForm.brandId = detail.brandId ?? undefined;
      editForm.spec = detail.spec || undefined;
      editForm.barcode = detail.barcode || undefined;
      editForm.image = detail.image || undefined;
      editForm.price = detail.price ?? undefined;
      editForm.deliveryMethods = detail.deliveryMethods?.length
        ? detail.deliveryMethods
        : undefined;
      editForm.deliverCode = detail.deliverCode || undefined;
      editForm.remark = detail.remark || undefined;
      editForm.status = detail.status ?? 'ENABLE';
      editForm.version = detail.version;
      originalNullable.spec = detail.spec || undefined;
      originalNullable.barcode = detail.barcode || undefined;
      originalNullable.image = detail.image || undefined;
      originalNullable.price = detail.price ?? undefined;
      originalNullable.deliverCode = detail.deliverCode || undefined;
      originalNullable.remark = detail.remark || undefined;
      originalNullable.categoryId = detail.categoryId ?? undefined;
      originalNullable.brandId = detail.brandId ?? undefined;

      // 已停用物料 / 分类 / 品牌不在候选中时补一条，保证编辑态正确回显
      if (detail.materialId && !materials.value.some((item) => item.id === detail.materialId)) {
        materials.value = [
          {
            id: detail.materialId,
            code: detail.materialCode,
            name: detail.materialName || `物料ID ${detail.materialId}`,
            materialType: detail.materialType,
          } as MaterialDTO,
          ...materials.value,
        ];
      }
      if (detail.categoryId && !findCategoryNode(categoryTree.value, detail.categoryId)) {
        categoryTree.value = [
          {
            id: detail.categoryId,
            name: detail.categoryName || `分类ID ${detail.categoryId}`,
            status: 'ENABLE',
          } as SkuCategoryTreeNode,
          ...categoryTree.value,
        ];
      }
      if (detail.brandId && !brandOptions.value.some((item) => item.id === detail.brandId)) {
        brandOptions.value = [
          {
            id: detail.brandId,
            name: detail.brandName || `品牌ID ${detail.brandId}`,
          } as BrandDTO,
          ...brandOptions.value,
        ];
      }

      const rowIds = new Map<number, number>();
      (detail.attrValues ?? []).forEach((item) => {
        if (item.id) rowIds.set(item.attrId, item.id);
      });
      attrRowIds.value = rowIds;
      attrInputs.value = (detail.attrValues ?? []).map((item) => {
        const attr = attrList.value.find((e) => e.id === item.attrId);
        return { attrId: item.attrId, value: fromAttrValueText(attr, item.attrValue) };
      });
      attachments.value = (detail.attachments ?? []).map((item) => ({
        ...item,
        key: genAttachmentKey(),
      }));
    } catch {
      detailReady.value = false;
      message.error('SKU详情加载失败，暂不能保存');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getSkuStatusOptions().then((options) => {
  statusOptions.value = options;
});
getSkuMaterialTypeOptions().then((options) => {
  materialTypeOptions.value = options;
});
getSkuDeliveryMethodOptions().then((options) => {
  deliveryMethodOptions.value = options;
});

/** 提交新增/修改（由抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  if (isEdit.value && !detailReady.value) {
    message.error('SKU详情加载失败，暂不能保存');
    return false;
  }
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  // 属性定义未就绪时跳过必填前端校验，由后端按存量值校验；提交时也不会下发 attrValues
  if (attrCandidatesReady.value) {
    const missing = attrInputs.value
      .filter((row) => {
        const item = attrScope.value.get(row.attrId);
        return item?.required && isAttrValueEmpty(row.value);
      })
      .map((row) => attrScope.value.get(row.attrId)?.attr.name ?? `属性#${row.attrId}`);
    if (missing.length > 0) {
      message.error(`以下扩展属性必填：${missing.join('、')}`);
      return false;
    }
  }

  saving.value = true;
  try {
    const params: SkuUpsertParams = {
      name: editForm.name.trim(),
      materialId: editForm.materialId as number,
      status: editForm.status ?? 'ENABLE',
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
      params.version = editForm.version;
      const updateNullFields: string[] = [];
      if (originalNullable.categoryId !== undefined && editForm.categoryId === undefined) {
        updateNullFields.push('categoryId');
      }
      if (originalNullable.brandId !== undefined && editForm.brandId === undefined) {
        updateNullFields.push('brandId');
      }
      if (originalNullable.spec && !editForm.spec?.trim()) updateNullFields.push('spec');
      if (originalNullable.barcode && !editForm.barcode?.trim()) {
        updateNullFields.push('barcode');
      }
      if (originalNullable.image && !editForm.image?.trim()) {
        updateNullFields.push('image');
      }
      if (originalNullable.price !== undefined && editForm.price === undefined) {
        updateNullFields.push('price');
      }
      if (originalNullable.remark && !editForm.remark?.trim()) {
        updateNullFields.push('remark');
      }
      if (originalNullable.deliverCode && !editForm.deliverCode?.trim()) {
        updateNullFields.push('deliverCode');
      }
      if (updateNullFields.length > 0) params.updateNullFields = updateNullFields;
    } else {
      if (editForm.code?.trim()) params.code = editForm.code.trim();
    }
    if (editForm.categoryId !== undefined) params.categoryId = editForm.categoryId;
    if (editForm.brandId !== undefined) params.brandId = editForm.brandId;
    if (editForm.spec?.trim()) params.spec = editForm.spec.trim();
    if (editForm.barcode?.trim()) params.barcode = editForm.barcode.trim();
    if (editForm.image?.trim()) params.image = editForm.image.trim();
    if (editForm.price !== undefined) params.price = editForm.price;
    if (editForm.deliveryMethods?.length) params.deliveryMethods = editForm.deliveryMethods;
    if (editForm.deliverCode?.trim()) params.deliverCode = editForm.deliverCode.trim();
    if (editForm.remark?.trim()) params.remark = editForm.remark.trim();

    // 附件全量覆盖：未上传地址的行过滤掉，保留行 ID 以便服务端就地更新
    params.attachments = attachments.value
      .filter((row) => row.url)
      .map((row) => ({
        ...(row.id ? { id: row.id } : {}),
        name: row.name?.trim() || row.url,
        fileType: row.fileType ?? 'IMAGE',
        url: row.url,
        priority: row.priority ?? 0,
      }));

    // 属性定义就绪才下发：不传表示不修改，避免加载失败时把已有取值误清空
    if (attrCandidatesReady.value) {
      const attrValues: SkuAttrValueInput[] = [];
      attrInputs.value.forEach((row) => {
        const item = attrScope.value.get(row.attrId);
        if (!item) return;
        const text = toAttrValueText(item.attr, row.value);
        if (!text) return;
        const rowId = attrRowIds.value.get(row.attrId);
        attrValues.push({
          ...(rowId ? { id: rowId } : {}),
          attrId: row.attrId,
          attrValue: text,
        });
      });
      params.attrValues = attrValues;
    }

    await upsertSkuApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

defineExpose({ saving, submit });
</script>

<template>
  <Spin :spinning="loading">
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="SKU说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>一个物料可关联多个 SKU，SKU 继承物料的基础计量单位与物料类型。</li>
          <li>履约方式按物料类型生成：虚拟物料仅「虚拟发货」，实物物料为快递/自提/核销，可声明子集。</li>
          <li>SKU 分类与属性分别在「分类」「属性」页的 SKU 页签维护，属性不绑定分类、全局可用。</li>
          <li>SKU 编码创建后不可修改，更新必须回传列表/详情中的 version。</li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="editFormRef"
      :label-col="{ span: 5 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 19 }"
    >
      <Tabs size="small">
        <TabPane key="basic" tab="基本信息">
          <Form.Item label="SKU名称" name="name">
            <Input v-model:value="editForm.name" placeholder="请输入SKU名称" />
          </Form.Item>
          <Form.Item label="所属物料" name="materialId">
            <Select
              v-model:value="editForm.materialId"
              placeholder="请选择所属物料"
              show-search
              :field-names="{ label: 'label', value: 'value' }"
              :options="
                materials.map((item) => ({
                  label: materialLabel(item),
                  value: item.id,
                }))
              "
            />
          </Form.Item>
          <Form.Item label="物料类型">
            <span class="text-sm">
              {{
                materialTypeOptions.find((item) => item.code === selectedMaterialType)?.name ??
                selectedMaterialType ??
                '-'
              }}
            </span>
            <span class="ml-2 text-xs text-muted-foreground">由物料决定，SKU 不可修改</span>
          </Form.Item>
          <Form.Item label="SKU分类" name="categoryId">
            <TreeSelect
              v-model:value="editForm.categoryId"
              allow-clear
              placeholder="请选择SKU分类（可选）"
              tree-default-expand-all
              :tree-data="categoryTreeData"
            />
          </Form.Item>
          <Form.Item label="品牌" name="brandId">
            <Select
              v-model:value="editForm.brandId"
              allow-clear
              placeholder="请选择品牌（可选）"
              show-search
              :field-names="{ label: 'label', value: 'value' }"
              :options="
                brandOptions.map((item) => ({
                  label: item.code ? `${item.name}（${item.code}）` : item.name,
                  value: item.id,
                }))
              "
            />
          </Form.Item>
          <Form.Item label="SKU编码" name="code">
            <Input
              v-model:value="editForm.code"
              :disabled="isEdit"
              placeholder="留空由系统生成（创建后不可修改）"
            />
          </Form.Item>
          <Form.Item label="主图" name="image">
            <Input v-model:value="editForm.image" placeholder="主图 URL（OSS 等）" />
          </Form.Item>
          <Form.Item label="推荐售价" name="price">
            <InputNumber
              v-model:value="editForm.price"
              :min="0"
              :precision="2"
              class="w-full"
              placeholder="静态参考价，非实时成交价"
            />
          </Form.Item>
          <Form.Item label="销售规格" name="spec">
            <Input v-model:value="editForm.spec" placeholder="如 黑色/256G" />
          </Form.Item>
          <Form.Item label="SKU条码" name="barcode">
            <Input v-model:value="editForm.barcode" placeholder="租户内唯一，可留空" />
          </Form.Item>
          <Form.Item label="履约方式" name="deliveryMethods">
            <Select
              v-model:value="editForm.deliveryMethods"
              mode="multiple"
              allow-clear
              placeholder="不填则按物料类型自动填充"
              :options="
                deliveryMethodCandidates.map((item) => ({
                  label: item.name,
                  value: item.code,
                }))
              "
            />
          </Form.Item>
          <Form.Item v-if="isVirtualMaterial" label="交付物编码" name="deliverCode">
            <Input
              v-model:value="editForm.deliverCode"
              placeholder="虚拟交付物业务编码，仅虚拟物料可填"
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
          <Form.Item label="备注" name="remark">
            <Input v-model:value="editForm.remark" placeholder="请输入备注" />
          </Form.Item>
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
                  <span v-if="attrScope.get(row.attrId)?.required" class="text-red-500">*</span>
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
            暂无可用的扩展属性（可在「属性」页的 SKU 页签维护属性定义）。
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
              biz-type="sku-attachment"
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
