<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';
import type { TableColumnsType } from 'ant-design-vue';

import type {
  BrandDTO,
  EnableStatus,
  GoodsAttachmentInput,
  GoodsCategoryTreeNode,
  GoodsSpuUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Button,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Space,
  Spin,
  TabPane,
  Table,
  Tabs,
  TreeSelect,
} from 'ant-design-vue';

import {
  getBrandListApi,
  getGoodsCategoryTreeApi,
  getGoodsSpuDetailApi,
  getGoodsSpuStatusOptions,
  getSkuListApi,
  upsertGoodsSpuApi,
} from '#/api';

import RichTextEditor from '#/components/rich-text/RichTextEditor.vue';
import AttachmentManager from '#/components/attachment/AttachmentManager.vue';
import ImageUploader from '#/components/uploader/ImageUploader.vue';

const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);
const activeTab = ref('basic');

const editFormRef = ref();
const editForm = reactive<{
  attachments: GoodsAttachmentInput[];
  brandId?: number;
  categoryId?: number;
  code?: string;
  description?: string;
  detail?: string;
  id?: number;
  image?: string;
  name: string;
  priority?: number;
  status?: EnableStatus;
}>({
  name: '',
  code: undefined,
  categoryId: undefined,
  brandId: undefined,
  image: undefined,
  description: undefined,
  attachments: [],
  priority: 0,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入SPU名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const statusOptions = ref<WebOption[]>([]);
const brandOptions = ref<{ label: string; value: number }[]>([]);
const categoryTree = ref<GoodsCategoryTreeNode[]>([]);

/** SPU 下维护的销售 SKU 绑定行（key 仅用于表格行标识） */
interface SkuBindingRow {
  key: number;
  id?: number;
  mdSkuId?: number;
  mdSkuCode?: string;
  mdSkuName?: string;
  mdSkuSpec?: string;
  /** MDM 静态参考价，仅作为定价提示，不提交 */
  mdPrice?: number;
  price?: number;
  marketPrice?: number;
  priority?: number;
  status?: EnableStatus;
}

let rowSeq = 0;
const skuRows = ref<SkuBindingRow[]>([]);
const skuPickerValue = ref<number | undefined>();
const skuOptions = ref<{ label: string; value: number; code?: string; spec?: string; price?: number }[]>([]);

/** 候选只展示未绑定的 MDM SKU，避免重复添加 */
const availableSkuOptions = computed(() => {
  const bound = new Set(skuRows.value.map((r) => r.mdSkuId).filter(Boolean));
  return skuOptions.value.filter((o) => !bound.has(o.value));
});

const enabledSkuCount = computed(
  () => skuRows.value.filter((r) => r.status === 'ENABLE').length,
);

const skuColumns: TableColumnsType = [
  { dataIndex: 'mdSkuName', key: 'mdSkuName', title: 'MDM SKU', minWidth: 170 },
  { dataIndex: 'mdSkuSpec', key: 'mdSkuSpec', title: '规格', width: 90 },
  { dataIndex: 'mdPrice', key: 'mdPrice', title: '参考价', width: 85 },
  { dataIndex: 'price', key: 'price', title: '销售价', width: 120 },
  { dataIndex: 'marketPrice', key: 'marketPrice', title: '市场价', width: 120 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 75 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 130 },
];

/** 树形下拉数据结构（与 AntD TreeSelect DataNode 对齐） */
interface CategoryTreeData {
  children?: CategoryTreeData[];
  title: string;
  value: number;
}

function toCategoryTreeData(nodes: GoodsCategoryTreeNode[]): CategoryTreeData[] {
  return nodes.map((node) => ({
    title: node.name,
    value: node.id,
    children: node.children?.length ? toCategoryTreeData(node.children) : undefined,
  }));
}

const categoryTreeData = computed<CategoryTreeData[]>(() => toCategoryTreeData(categoryTree.value));

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = undefined;
  editForm.categoryId = undefined;
  editForm.brandId = undefined;
  editForm.image = undefined;
  editForm.description = undefined;
  editForm.detail = undefined;
  editForm.attachments = [];
  editForm.priority = 0;
  editForm.status = 'ENABLE';
  skuRows.value = [];
  skuPickerValue.value = undefined;
}

async function loadCandidates() {
  await getGoodsCategoryTreeApi({ limitSize: 1000 })
    .then((tree) => {
      categoryTree.value = tree;
    })
    .catch(() => {});
  // 品牌与 SKU 身份都来自 MDM，ECS 只保存 ID
  await getBrandListApi({ status: 'ENABLE', limitSize: 1000 })
    .then((list) => {
      brandOptions.value = list.map((b: BrandDTO) => ({ label: b.name, value: b.id as number }));
    })
    .catch(() => {});
  await getSkuListApi({ status: 'ENABLE', limitSize: 200 })
    .then((list) => {
      skuOptions.value = list.map((s) => ({
        label: `${s.code ?? ''} ${s.name}${s.spec ? `（${s.spec}）` : ''}`.trim(),
        value: s.id as number,
        code: s.code,
        spec: s.spec,
        price: s.price,
      }));
    })
    .catch(() => {});
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    await loadCandidates();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getGoodsSpuDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name;
      editForm.code = detail.code || undefined;
      editForm.categoryId = detail.categoryId ?? undefined;
      editForm.brandId = detail.brandId ?? undefined;
      editForm.image = detail.image || undefined;
      editForm.description = detail.description || undefined;
      editForm.detail = detail.detail || undefined;
      editForm.attachments = (detail.attachments ?? []).map((a) => ({
        name: a.name,
        fileType: a.fileType ?? 'IMAGE',
        url: a.url ?? '',
        priority: a.priority ?? 0,
      }));
      editForm.priority = detail.priority ?? 0;
      editForm.status = detail.status ?? 'ENABLE';
      skuRows.value = (detail.skus ?? []).map((s) => {
        const option = skuOptions.value.find((o) => o.value === s.mdSkuId);
        return {
          key: ++rowSeq,
          id: s.id,
          mdSkuId: s.mdSkuId,
          mdSkuCode: s.mdSkuCode,
          mdSkuName: s.mdSkuName,
          mdSkuSpec: s.mdSkuSpec ?? option?.spec ?? undefined,
          mdPrice: option?.price,
          price: s.price,
          marketPrice: s.marketPrice ?? undefined,
          priority: s.priority,
          status: s.status,
        };
      });
    } catch {
      message.error('SPU详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getGoodsSpuStatusOptions().then((options) => {
  statusOptions.value = options;
});

function addSkuBinding(value: unknown) {
  const mdSkuId = typeof value === 'number' ? value : Number(value);
  skuPickerValue.value = undefined;
  if (!Number.isInteger(mdSkuId) || skuRows.value.some((r) => r.mdSkuId === mdSkuId)) {
    return;
  }
  const option = skuOptions.value.find((o) => o.value === mdSkuId);
  skuRows.value.push({
    key: ++rowSeq,
    mdSkuId,
    mdSkuCode: option?.code,
    mdSkuName: option?.label,
    mdSkuSpec: option?.spec,
    mdPrice: option?.price,
    price: option?.price ?? 0,
    marketPrice: option?.price ?? undefined,
    priority: skuRows.value.length,
    status: 'ENABLE',
  });
}

function removeSkuBinding(row: SkuBindingRow) {
  skuRows.value = skuRows.value.filter((r) => r.key !== row.key)
    .map((r, index) => ({ ...r, priority: index }));
}

function moveSkuBinding(row: SkuBindingRow, offset: number) {
  const from = skuRows.value.findIndex((r) => r.key === row.key);
  const to = from + offset;
  if (from < 0 || to < 0 || to >= skuRows.value.length) {
    return;
  }
  const rows = [...skuRows.value];
  [rows[from], rows[to]] = [rows[to]!, rows[from]!];
  skuRows.value = rows.map((r, index) => ({ ...r, priority: index }));
}

function setAllSkuStatus(status: EnableStatus) {
  skuRows.value = skuRows.value.map((r) => ({ ...r, status }));
}

async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    activeTab.value = 'basic';
    return false;
  }
  if (skuRows.value.some((r) => !r.mdSkuId)) {
    activeTab.value = 'sku';
    message.error('存在未选择MDM SKU的绑定行');
    return false;
  }
  const mdSkuIds = skuRows.value.map((r) => r.mdSkuId);
  if (new Set(mdSkuIds).size !== mdSkuIds.length) {
    activeTab.value = 'sku';
    message.error('同一SPU不能重复绑定同一个MDM SKU');
    return false;
  }
  saving.value = true;
  try {
    const params: GoodsSpuUpsertParams = {
      name: editForm.name,
      priority: editForm.priority ?? 0,
      status: editForm.status ?? 'ENABLE',
      // 始终提交绑定数组：空数组表示清空，后端按此全量覆盖
      skus: skuRows.value.map((r) => ({
        id: r.id,
        mdSkuId: r.mdSkuId as number,
        price: r.price ?? 0,
        marketPrice: r.marketPrice,
        priority: r.priority,
        status: r.status,
      })),
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else if (editForm.code) {
      params.code = editForm.code;
    }
    if (editForm.categoryId !== undefined) params.categoryId = editForm.categoryId;
    if (editForm.brandId !== undefined) params.brandId = editForm.brandId;
    if (editForm.image !== undefined) params.image = editForm.image;
    if (editForm.description !== undefined) params.description = editForm.description;
    if (editForm.detail !== undefined) params.detail = editForm.detail;
    params.attachments = editForm.attachments;
    await upsertGoodsSpuApi(params);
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
    <Form
      ref="editFormRef"
      :label-col="{ span: 4 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 20 }"
    >
      <Tabs v-model:activeKey="activeTab">
        <TabPane key="basic" tab="基础信息">
          <Form.Item label="SPU名称" name="name">
            <Input v-model:value="editForm.name" placeholder="请输入SPU名称" />
          </Form.Item>
          <Form.Item label="SPU编码" name="code">
            <Input
              v-model:value="editForm.code"
              :disabled="isEdit"
              placeholder="留空由系统生成（创建后不可修改）"
            />
          </Form.Item>
          <Form.Item label="所属分类" name="categoryId">
            <TreeSelect
              v-model:value="editForm.categoryId"
              allow-clear
              :tree-data="categoryTreeData"
              placeholder="请选择分类"
              tree-default-expand-all
              tree-node-filter-prop="name"
            />
          </Form.Item>
          <Form.Item label="所属品牌" name="brandId">
            <Select
              v-model:value="editForm.brandId"
              allow-clear
              show-search
              option-filter-prop="label"
              placeholder="请选择 MDM 品牌"
              :options="brandOptions"
            />
          </Form.Item>
          <Form.Item label="排序" name="priority">
            <InputNumber
              v-model:value="editForm.priority"
              :min="0"
              class="w-full"
              placeholder="数字越小越靠前"
            />
          </Form.Item>
          <Form.Item label="状态" name="status">
            <Select
              v-model:value="editForm.status"
              :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
            />
          </Form.Item>
          <Form.Item label="商品描述" name="description">
            <Input.TextArea
              v-model:value="editForm.description"
              :rows="3"
              placeholder="请输入商品描述"
            />
          </Form.Item>
        </TabPane>
        <TabPane key="sku" :tab="`销售SKU（${skuRows.length}）`">
          <Form.Item label="销售SKU" name="skus">
        <div class="space-y-2">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <span class="text-sm text-muted-foreground">
              已绑定 {{ skuRows.length }} 个（启用 {{ enabledSkuCount }} 个），可继续从 MDM 主档添加多个 SKU
            </span>
            <Space size="small">
              <Button size="small" type="link" @click="setAllSkuStatus('ENABLE')">
                全部启用
              </Button>
              <Button size="small" type="link" @click="setAllSkuStatus('DISABLE')">
                全部停用
              </Button>
            </Space>
          </div>
          <Select
            v-model:value="skuPickerValue"
            show-search
            allow-clear
            option-filter-prop="label"
            placeholder="搜索 MDM SKU 编码或名称，选择后可继续添加下一个"
            :options="availableSkuOptions"
            :max-tag-count="1"
            @select="addSkuBinding"
          />
          <Table
            :columns="skuColumns"
            :data-source="skuRows"
            :pagination="false"
            row-key="key"
            size="small"
            :locale="{ emptyText: '尚未绑定销售 SKU，请从上方 MDM SKU 主档选择' }"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'mdSkuName'">
                <div class="font-medium">{{ (record as SkuBindingRow).mdSkuName }}</div>
                <div class="text-xs text-muted-foreground">
                  {{ (record as SkuBindingRow).mdSkuCode }}
                </div>
              </template>
              <template v-else-if="column.key === 'mdPrice'">
                <span class="text-muted-foreground">
                  {{ (record as SkuBindingRow).mdPrice != null ? `¥${(record as SkuBindingRow).mdPrice}` : '-' }}
                </span>
              </template>
              <template v-else-if="column.key === 'price'">
                <InputNumber
                  v-model:value="(record as SkuBindingRow).price"
                  :min="0"
                  :precision="2"
                  class="w-full"
                  placeholder="销售价"
                />
              </template>
              <template v-else-if="column.key === 'marketPrice'">
                <InputNumber
                  v-model:value="(record as SkuBindingRow).marketPrice"
                  :min="0"
                  :precision="2"
                  class="w-full"
                  placeholder="市场价"
                />
              </template>
              <template v-else-if="column.key === 'priority'">
                <InputNumber
                  v-model:value="(record as SkuBindingRow).priority"
                  :min="0"
                  class="w-full"
                />
              </template>
              <template v-else-if="column.key === 'status'">
                <Select
                  v-model:value="(record as SkuBindingRow).status"
                  :options="[
                    { label: '启用', value: 'ENABLE' },
                    { label: '停用', value: 'DISABLE' },
                  ]"
                  size="small"
                  class="w-full"
                />
              </template>
              <template v-else-if="column.key === 'operation'">
                <Space size="small">
                  <Button
                    size="small"
                    type="link"
                    :disabled="skuRows[0]?.key === (record as SkuBindingRow).key"
                    @click="moveSkuBinding(record as SkuBindingRow, -1)"
                  >
                    上移
                  </Button>
                  <Button
                    size="small"
                    type="link"
                    :disabled="skuRows[skuRows.length - 1]?.key === (record as SkuBindingRow).key"
                    @click="moveSkuBinding(record as SkuBindingRow, 1)"
                  >
                    下移
                  </Button>
                  <Button
                    size="small"
                    type="link"
                    danger
                    @click="removeSkuBinding(record as SkuBindingRow)"
                  >
                    移除
                  </Button>
                </Space>
              </template>
            </template>
          </Table>
        </div>
          </Form.Item>
        </TabPane>
        <TabPane key="media" tab="图片与附件">
          <Form.Item label="主图" name="image">
            <ImageUploader
              v-model="editForm.image"
              biz-type="spu-image"
              tip="上传图片（1:1 裁剪）后获得访问地址，保存时提交"
              upload-text="上传主图"
            />
          </Form.Item>
          <Form.Item label="附件">
            <AttachmentManager v-model="editForm.attachments" />
          </Form.Item>
        </TabPane>
        <TabPane key="detail" tab="图文详情">
          <Form.Item label="图文详情" name="detail">
            <RichTextEditor v-model="editForm.detail" biz-type="spu-detail" />
          </Form.Item>
        </TabPane>
      </Tabs>
    </Form>
  </Spin>
</template>
