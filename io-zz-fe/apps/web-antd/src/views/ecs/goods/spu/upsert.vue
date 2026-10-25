<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  GoodsAttachmentInput,
  GoodsBrandDTO,
  GoodsCategoryTreeNode,
  GoodsSpuUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  TreeSelect,
} from 'ant-design-vue';

import {
  getGoodsBrandListApi,
  getGoodsCategoryTreeApi,
  getGoodsSpuDetailApi,
  getGoodsSpuStatusOptions,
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
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    // 候选数据：分类树 + 品牌列表（失败不影响主流程）
    await getGoodsCategoryTreeApi({ limitSize: 1000 })
      .then((tree) => {
        categoryTree.value = tree;
      })
      .catch(() => {});
    await getGoodsBrandListApi({ status: 'ENABLE' })
      .then((list) => {
        brandOptions.value = list.map((b: GoodsBrandDTO) => ({ label: b.name, value: b.id }));
      })
      .catch(() => {});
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

async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    const params: GoodsSpuUpsertParams = {
      name: editForm.name,
      priority: editForm.priority ?? 0,
      status: editForm.status ?? 'ENABLE',
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else if (editForm.code) {
      params.code = editForm.code;
    }
    if (editForm.categoryId !== undefined) params.categoryId = editForm.categoryId;
    if (editForm.brandId !== undefined) params.brandId = editForm.brandId;
    // 主图 / 描述 / 图文详情：用 undefined 区分「未改动」与「清空」，清空时传空串才能真正覆盖旧值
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
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="SPU 说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>SPU 编码创建后不可修改；分类 / 品牌只需选择，名称由系统按 ID 自动回填。</li>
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
          placeholder="请选择品牌"
          :options="brandOptions"
        />
      </Form.Item>
      <Form.Item label="主图" name="image">
        <ImageUploader
          v-model="editForm.image"
          biz-type="spu-image"
          tip="上传图片（1:1 裁剪）后获得访问地址，保存时提交"
          upload-text="上传主图"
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
          :rows="2"
          placeholder="请输入商品描述"
        />
      </Form.Item>
      <Form.Item label="图文详情" name="detail">
        <RichTextEditor v-model="editForm.detail" biz-type="spu-detail" />
      </Form.Item>
      <Form.Item label="附件">
        <AttachmentManager v-model="editForm.attachments" />
      </Form.Item>
    </Form>
  </Spin>
</template>
