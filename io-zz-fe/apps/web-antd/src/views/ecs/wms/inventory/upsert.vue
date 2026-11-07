<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  GoodsSkuDTO,
  WmsInventoryUpsertParams,
  WmsWarehouseDTO,
} from '#/api';

import { getGoodsSkuListApi } from '#/api/ecs/goods-sku';
import { getWmsWarehouseListApi } from '#/api/ecs/wms-warehouse';
import { getWmsInventoryDetailApi, upsertWmsInventoryApi } from '#/api/ecs/wms-inventory';

import { reactive, ref, watch } from 'vue';

import {
  Alert,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
} from 'ant-design-vue';

/** 编辑时的库存 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 当前是否为编辑模式 */
const isEdit = ref(false);
/** 详情回填/保存中标记 */
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();
const editForm = reactive<{
  availableQty?: number;
  code?: string;
  id?: number;
  lockedQty?: number;
  safetyStock?: number;
  skuId?: number;
  skuCode?: string;
  skuName?: string;
  status?: EnableStatus;
  warehouseId?: number;
  warehouseName?: string;
}>({
  code: undefined,
  skuId: undefined,
  skuCode: undefined,
  skuName: undefined,
  warehouseId: undefined,
  warehouseName: undefined,
  availableQty: 0,
  lockedQty: 0,
  safetyStock: 0,
  status: 'ENABLE',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  skuId: [{ required: true, message: '请选择商品SKU', trigger: 'change' }],
  warehouseId: [{ required: true, message: '请选择仓库', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

/** SKU 选项（value=id，label=名称(编码)） */
const skuOptions = ref<{ label: string; value: number }[]>([]);
/** SKU 原数据映射（用于回填冗余字段 skuCode/skuName） */
const skuMap = ref<Record<number, GoodsSkuDTO>>({});
/** 仓库选项（value=id，label=名称） */
const warehouseOptions = ref<{ label: string; value: number }[]>([]);

/** 重置为新增默认值 */
function resetForm() {
  editForm.id = undefined;
  editForm.code = undefined;
  editForm.skuId = undefined;
  editForm.skuCode = undefined;
  editForm.skuName = undefined;
  editForm.warehouseId = undefined;
  editForm.warehouseName = undefined;
  editForm.availableQty = 0;
  editForm.lockedQty = 0;
  editForm.safetyStock = 0;
  editForm.status = 'ENABLE';
}

/** SKU 选择：回填冗余字段（随 skuId 变化同步） */
watch(
  () => editForm.skuId,
  (val) => {
    const found = val != null ? skuMap.value[val] : undefined;
    editForm.skuCode = found?.code;
    editForm.skuName = found?.name;
  },
);

/** 仓库选择：回填冗余字段（随 warehouseId 变化同步） */
watch(
  () => editForm.warehouseId,
  (val) => {
    const found = warehouseOptions.value.find((item) => item.value === val);
    editForm.warehouseName = found?.label;
  },
);

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) return;
    loading.value = true;
    try {
      const detail = await getWmsInventoryDetailApi(id as number);
      editForm.id = detail.id;
      editForm.code = detail.code || undefined;
      editForm.skuId = detail.skuId;
      editForm.skuCode = detail.skuCode || undefined;
      editForm.skuName = detail.skuName || undefined;
      editForm.warehouseId = detail.warehouseId;
      editForm.warehouseName = detail.warehouseName || undefined;
      editForm.availableQty = detail.availableQty ?? 0;
      editForm.lockedQty = detail.lockedQty ?? 0;
      editForm.safetyStock = detail.safetyStock ?? 0;
      editForm.status = detail.status ?? 'ENABLE';
    } catch {
      message.error('库存详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 加载 SKU / 仓库下拉选项 */
function loadOptions() {
  getGoodsSkuListApi({ limitSize: 200 }).then((list) => {
    const map: Record<number, GoodsSkuDTO> = {};
    skuOptions.value = (list ?? []).map((item: GoodsSkuDTO) => {
      map[item.id] = item;
      return {
        label: item.name ? `${item.name}${item.code ? ` (${item.code})` : ''}` : (item.code ?? String(item.id)),
        value: item.id,
      };
    });
    skuMap.value = map;
  });
  getWmsWarehouseListApi({ limitSize: 200 }).then((list) => {
    warehouseOptions.value = (list ?? []).map((item: WmsWarehouseDTO) => ({
      label: item.name || (item.code ?? String(item.id)),
      value: item.id,
    }));
  });
}
loadOptions();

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
    const params: WmsInventoryUpsertParams = {
      skuId: editForm.skuId as number, // 已校验必填
      warehouseId: editForm.warehouseId as number, // 已校验必填
      // 可用/锁定数量只能经「记录变动」变更，upsert 不传（后端会拒绝直接改数量）
      safetyStock: editForm.safetyStock ?? 0,
      status: editForm.status ?? 'ENABLE',
    };
    if (isEdit.value && editForm.id) {
      params.id = editForm.id;
    } else if (editForm.code) {
      params.code = editForm.code;
    }
    // 冗余字段：随 SKU / 仓库选择回填（优先用表单已填值）
    if (editForm.skuCode !== undefined) params.skuCode = editForm.skuCode;
    if (editForm.skuName !== undefined) params.skuName = editForm.skuName;
    if (editForm.warehouseName !== undefined) params.warehouseName = editForm.warehouseName;
    await upsertWmsInventoryApi(params);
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
      message="库存说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>库存按 (仓库 + SKU) 维度唯一；总数量由系统按「可用 + 锁定」计算，无需填写。</li>
          <li>可用/锁定数量用于初始建账；后续库存变动请走「出入库流水 - 记录变动」。</li>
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
      <Form.Item label="库存编码" name="code">
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="留空由系统生成（创建后不可修改）"
        />
      </Form.Item>
      <Form.Item label="商品SKU" name="skuId">
        <Select
          v-model:value="editForm.skuId"
          :disabled="isEdit"
          :options="skuOptions"
          placeholder="请选择商品SKU"
          show-search
        />
      </Form.Item>
      <Form.Item label="所属仓库" name="warehouseId">
        <Select
          v-model:value="editForm.warehouseId"
          :disabled="isEdit"
          :options="warehouseOptions"
          placeholder="请选择仓库"
          show-search
        />
      </Form.Item>
      <Form.Item label="可用数量" name="availableQty">
        <InputNumber v-model:value="editForm.availableQty" :disabled="true" :min="0" :precision="3" class="w-full" />
      </Form.Item>
      <Form.Item label="锁定数量" name="lockedQty">
        <InputNumber v-model:value="editForm.lockedQty" :disabled="true" :min="0" :precision="3" class="w-full" />
      </Form.Item>
      <Form.Item label="安全库存" name="safetyStock">
        <InputNumber v-model:value="editForm.safetyStock" :min="0" :precision="3" class="w-full" />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="[
            { label: '启用', value: 'ENABLE' },
            { label: '禁用', value: 'DISABLE' },
          ]"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
