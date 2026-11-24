<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  SkuDTO,
  WmsCoreStockPolicyUpsertParams,
  WmsCoreWarehouseDTO,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import {
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  getSkuListApi,
  getWmsCoreStockPolicyDetailApi,
  getWmsCoreWarehouseListApi,
  upsertWmsCoreStockPolicyApi,
} from '#/api';

/** 编辑 ID（不传表示新增） */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);
const formRef = ref();

const form = reactive<{
  id?: number;
  remark?: string;
  safetyStock?: number;
  skuCode?: string;
  skuId?: number;
  skuName?: string;
  version?: number;
  warehouseId?: number;
}>({
  id: undefined,
  remark: undefined,
  safetyStock: 0,
  skuCode: undefined,
  skuId: undefined,
  skuName: undefined,
  version: undefined,
  warehouseId: undefined,
});

const rules: Record<string, RuleObject | RuleObject[]> = {
  skuId: [{ required: true, message: '请选择商品SKU', trigger: 'change' }],
  warehouseId: [{ required: true, message: '请选择仓库', trigger: 'change' }],
  safetyStock: [{ required: true, message: '请输入安全库存' }],
};

const skuOptions = ref<{ label: string; value: number }[]>([]);
const skuMap = ref<Record<number, SkuDTO>>({});
const warehouseOptions = ref<{ label: string; value: number }[]>([]);

function resetForm() {
  form.id = undefined;
  form.remark = undefined;
  form.safetyStock = 0;
  form.skuCode = undefined;
  form.skuId = undefined;
  form.skuName = undefined;
  form.version = undefined;
  form.warehouseId = undefined;
}

/** 选择 SKU 后回填编码/名称（后端要求 skuCode 必填） */
watch(
  () => form.skuId,
  (val) => {
    const sku =
      val === undefined || val === null ? undefined : skuMap.value[val];
    form.skuCode = sku?.code;
    form.skuName = sku?.name;
  },
);

watch(
  () => props.id,
  async (id) => {
    resetForm();
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getWmsCoreStockPolicyDetailApi(id as number);
      form.id = detail.id;
      form.warehouseId = detail.warehouseId;
      form.skuId = detail.skuId;
      form.skuCode = detail.skuCode;
      form.skuName = detail.skuName;
      form.safetyStock = detail.safetyStock ?? 0;
      form.remark = detail.remark;
      form.version = detail.version;
    } catch {
      message.error('策略详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getSkuListApi({ limitSize: 200 })
  .then((list) => {
    const map: Record<number, SkuDTO> = {};
    skuOptions.value = (list ?? []).map((item: SkuDTO) => {
      map[item.id] = item;
      return {
        label: item.name
          ? `${item.name}${item.code ? ` (${item.code})` : ''}`
          : item.code || String(item.id),
        value: item.id,
      };
    });
    skuMap.value = map;
  })
  .catch(() => {
    skuOptions.value = [];
  });

getWmsCoreWarehouseListApi({ limitSize: 200 })
  .then((list) => {
    warehouseOptions.value = (list ?? []).map((item: WmsCoreWarehouseDTO) => ({
      label: item.name || item.code || String(item.id),
      value: item.id,
    }));
  })
  .catch(() => {
    warehouseOptions.value = [];
  });

/** 提交（由抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  try {
    await formRef.value?.validate();
  } catch {
    return false;
  }
  if (!form.skuCode) {
    message.error('所选商品SKU缺少编码，请重新选择');
    return false;
  }
  saving.value = true;
  try {
    const params: WmsCoreStockPolicyUpsertParams = {
      warehouseId: form.warehouseId as number,
      skuId: form.skuId as number,
      skuCode: form.skuCode,
      skuName: form.skuName,
      safetyStock: form.safetyStock ?? 0,
    };
    if (isEdit.value && form.id) {
      params.id = form.id;
      params.version = form.version;
    }
    if (form.remark?.trim()) {
      params.remark = form.remark.trim();
    } else if (isEdit.value) {
      // 编辑时清空备注需显式声明置空
      params.updateNullFields = ['remark'];
    }
    await upsertWmsCoreStockPolicyApi(params);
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
      ref="formRef"
      :label-col="{ span: 5 }"
      :model="form"
      :rules="rules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item label="仓库" name="warehouseId">
        <Select
          v-model:value="form.warehouseId"
          :disabled="isEdit"
          :options="warehouseOptions"
          placeholder="请选择仓库（创建后不可修改）"
          show-search
        />
      </Form.Item>
      <Form.Item label="商品SKU" name="skuId">
        <Select
          v-model:value="form.skuId"
          :disabled="isEdit"
          :options="skuOptions"
          placeholder="请选择商品SKU（创建后不可修改）"
          show-search
        />
      </Form.Item>
      <Form.Item label="SKU编码">
        <Input :value="form.skuCode || '-'" disabled />
      </Form.Item>
      <Form.Item label="安全库存" name="safetyStock">
        <InputNumber
          v-model:value="form.safetyStock"
          :min="0"
          :precision="3"
          class="w-full"
        />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input v-model:value="form.remark" placeholder="请输入备注" />
      </Form.Item>
    </Form>
  </Spin>
</template>
