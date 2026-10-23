<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { EnableStatus, WebOption, ProductItemDTO } from '#/api';

import { reactive, ref, watch } from 'vue';

import { Alert, Button, Form, Input, InputNumber, message, Select, Space, Spin, Table } from 'ant-design-vue';

import {
  getProductDetailApi,
  getProductStatusOptions,
  upsertProductApi,
} from '#/api';

const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  id?: number;
  name: string;
  categoryId?: number;
  code?: string;
  price?: number;
  cover?: string;
  description?: string;
  status?: EnableStatus;
}>({
  name: '',
  categoryId: undefined,
  code: '',
  price: 0,
  cover: '',
  description: '',
  status: 'ENABLE',
});

/** SKU 子表（全量覆盖） */
const items = ref<ProductItemDTO[]>([]);

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入商品名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

const statusOptions = ref<WebOption[]>([]);

const itemColumns = [
  { dataIndex: 'skuCode', key: 'skuCode', title: 'SKU 编码' },
  { dataIndex: 'spec', key: 'spec', title: '规格' },
  { dataIndex: 'price', key: 'price', title: '价格' },
  { dataIndex: 'stock', key: 'stock', title: '库存' },
  { dataIndex: 'status', key: 'status', title: '状态' },
  { dataIndex: 'operation', key: 'operation', title: '操作', width: 80 },
];

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.categoryId = undefined;
  editForm.code = '';
  editForm.price = 0;
  editForm.cover = '';
  editForm.description = '';
  editForm.status = 'ENABLE';
  items.value = [];
}

function addItem() {
  items.value.push({
    skuCode: '',
    spec: '',
    price: 0,
    stock: 0,
    status: 'ENABLE',
  });
}

function removeItem(index: number) {
  items.value.splice(index, 1);
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getProductDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name;
      editForm.categoryId = detail.categoryId;
      editForm.code = detail.code ?? '';
      editForm.price = detail.price ?? 0;
      editForm.cover = detail.cover ?? '';
      editForm.description = detail.description ?? '';
      editForm.status = detail.status ?? 'ENABLE';
      items.value = (detail.items ?? []).map((e) => ({ ...e }));
    } catch {
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getProductStatusOptions().then((options) => {
  statusOptions.value = options;
});

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    await upsertProductApi({
      name: editForm.name,
      categoryId: editForm.categoryId,
      code: editForm.code,
      price: editForm.price,
      cover: editForm.cover,
      description: editForm.description,
      status: editForm.status as EnableStatus,
      items: items.value,
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    });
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
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="商品说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>商品为 SPU，SKU 在下方子表中维护（全量覆盖，传空数组表示清空）。</li>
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
      <Form.Item label="商品名称" name="name">
        <Input v-model:value="editForm.name" placeholder="请输入商品名称" />
      </Form.Item>
      <Form.Item label="分类ID" name="categoryId">
        <InputNumber v-model:value="editForm.categoryId" :min="0" class="w-full" />
      </Form.Item>
      <Form.Item label="货号" name="code">
        <Input v-model:value="editForm.code" placeholder="请输入货号" />
      </Form.Item>
      <Form.Item label="售价" name="price">
        <InputNumber v-model:value="editForm.price" :min="0" :precision="2" class="w-full" />
      </Form.Item>
      <Form.Item label="封面图" name="cover">
        <Input v-model:value="editForm.cover" placeholder="请输入封面图 URL" />
      </Form.Item>
      <Form.Item label="描述" name="description">
        <Input v-model:value="editForm.description" type="textarea" :rows="2" placeholder="请输入描述" />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
    </Form>

    <div class="mb-2 flex items-center justify-between">
      <span class="text-sm font-semibold">SKU 列表</span>
      <Button size="small" type="primary" @click="addItem">新增 SKU</Button>
    </div>
    <Table
      :columns="itemColumns"
      :data-source="items"
      :pagination="false"
      row-key="id"
      size="small"
    >
      <template #bodyCell="{ column, record, index }">
        <template v-if="column.key === 'skuCode'">
          <Input v-model:value="(record as ProductItemDTO).skuCode" size="small" />
        </template>
        <template v-if="column.key === 'spec'">
          <Input v-model:value="(record as ProductItemDTO).spec" size="small" />
        </template>
        <template v-if="column.key === 'price'">
          <InputNumber v-model:value="(record as ProductItemDTO).price" :min="0" :precision="2" size="small" class="w-full" />
        </template>
        <template v-if="column.key === 'stock'">
          <InputNumber v-model:value="(record as ProductItemDTO).stock" :min="0" size="small" class="w-full" />
        </template>
        <template v-if="column.key === 'status'">
          <Select
            v-model:value="(record as ProductItemDTO).status"
            size="small"
            :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </template>
        <template v-if="column.key === 'operation'">
          <Button size="small" type="link" danger @click="removeItem(index as number)">删除</Button>
        </template>
      </template>
    </Table>
  </Spin>
</template>
