<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  GoodsSkuDTO,
  WmsStockBizType,
  WmsStockDirection,
  WmsStockRecordReq,
  WmsWarehouseDTO,
} from '#/api';

import { getGoodsSkuListApi } from '#/api/ecs/goods-sku';
import { getWmsStockBizTypeOptions, getWmsStockDirectionOptions, recordWmsStockApi } from '#/api/ecs/wms-stock-record';
import { getWmsWarehouseListApi } from '#/api/ecs/wms-warehouse';

import { message, reactive, ref } from 'vue';

import {
  Alert,
  Form,
  Input,
  InputNumber,
  Select,
  Spin,
} from 'ant-design-vue';

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 保存中标记 */
const saving = ref(false);

const recordFormRef = ref();
const recordForm = reactive<{
  bizType?: WmsStockBizType;
  changeQty?: number;
  relatedOrderNo?: string;
  remark?: string;
  skuId?: number;
  warehouseId?: number;
}>({
  warehouseId: undefined,
  skuId: undefined,
  bizType: undefined,
  changeQty: undefined,
  relatedOrderNo: undefined,
  remark: undefined,
});

const recordRules: Record<string, RuleObject | RuleObject[]> = {
  warehouseId: [{ required: true, message: '请选择仓库', trigger: 'change' }],
  skuId: [{ required: true, message: '请选择商品SKU', trigger: 'change' }],
  bizType: [{ required: true, message: '请选择业务类型', trigger: 'change' }],
  changeQty: [
    { required: true, message: '请输入变动数量', trigger: 'blur' },
    {
      validator: (_rule, value) => (value && Number(value) > 0 ? Promise.resolve() : Promise.reject(new Error('变动数量必须为正数'))),
      trigger: 'blur',
    },
  ],
};

/** SKU 选项 */
const skuOptions = ref<{ label: string; value: number }[]>([]);
/** 仓库选项 */
const warehouseOptions = ref<{ label: string; value: number }[]>([]);
/** 业务类型选项 */
const bizTypeOptions = ref<{ label: string; value: string }[]>([]);
/** 方向（仅展示用，不传参） */
const directionOptions = ref<{ code: string; name: string }[]>([]);

/** 根据业务类型预览方向文案（便于录入时提示） */
function directionPreview(bizType?: WmsStockBizType): string {
  if (!bizType) return '-';
  if (bizType === 'ORDER_RESERVE' || bizType === 'ORDER_RELEASE' || bizType === 'ADJUST') {
    return '状态变更（不影响总量）';
  }
  if (bizType === 'ORDER_SHIP') return 'OUT 实物出';
  return 'IN 实物入';
}

function loadOptions() {
  getGoodsSkuListApi({ limitSize: 200 }).then((list) => {
    skuOptions.value = (list ?? []).map((item: GoodsSkuDTO) => ({
      label: item.name ? `${item.name}${item.code ? ` (${item.code})` : ''}` : (item.code ?? String(item.id)),
      value: item.id,
    }));
  });
  getWmsWarehouseListApi({ limitSize: 200 }).then((list) => {
    warehouseOptions.value = (list ?? []).map((item: WmsWarehouseDTO) => ({
      label: item.name || (item.code ?? String(item.id)),
      value: item.id,
    }));
  });
  getWmsStockBizTypeOptions().then((options) => {
    bizTypeOptions.value = options.map((item) => ({ label: item.name, value: item.code }));
  });
  getWmsStockDirectionOptions().then((options) => {
    directionOptions.value = options.map((item) => ({ code: item.code, name: item.name }));
  });
}
loadOptions();

/**
 * 提交记录（由抽屉底栏按钮调用）
 */
async function submit(): Promise<boolean> {
  try {
    await recordFormRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    const params: WmsStockRecordReq = {
      warehouseId: recordForm.warehouseId as number,
      skuId: recordForm.skuId as number,
      bizType: recordForm.bizType as WmsStockBizType,
      changeQty: Number(recordForm.changeQty),
    };
    if (recordForm.relatedOrderNo) params.relatedOrderNo = recordForm.relatedOrderNo;
    if (recordForm.remark) params.remark = recordForm.remark;
    await recordWmsStockApi(params);
    message.success('记录成功');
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
  <Spin :spinning="saving">
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="库存变动说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>记录一次变动将同步更新对应 (仓库 + SKU) 的库存台账，且写入流水便于追溯。</li>
          <li>下单占用/取消释放/发货出库/退货入库等均由本动作驱动，请确保业务类型选择正确。</li>
        </ul>
      </template>
    </Alert>
    <Form
      ref="recordFormRef"
      :label-col="{ span: 5 }"
      :model="recordForm"
      :rules="recordRules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item label="仓库" name="warehouseId">
        <Select
          v-model:value="recordForm.warehouseId"
          :options="warehouseOptions"
          placeholder="请选择仓库"
          show-search
        />
      </Form.Item>
      <Form.Item label="商品SKU" name="skuId">
        <Select
          v-model:value="recordForm.skuId"
          :options="skuOptions"
          placeholder="请选择商品SKU"
          show-search
        />
      </Form.Item>
      <Form.Item label="业务类型" name="bizType">
        <Select
          v-model:value="recordForm.bizType"
          :options="bizTypeOptions"
          placeholder="请选择业务类型"
        />
      </Form.Item>
      <Form.Item v-if="recordForm.bizType" label="影响预览">
        <Tag>{{ directionPreview(recordForm.bizType) }}</Tag>
      </Form.Item>
      <Form.Item label="变动数量" name="changeQty">
        <InputNumber v-model:value="recordForm.changeQty" :min="0" :precision="3" class="w-full" placeholder="正数" />
      </Form.Item>
      <Form.Item label="关联单号" name="relatedOrderNo">
        <Input v-model:value="recordForm.relatedOrderNo" placeholder="如订单号（选填）" />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input.TextArea v-model:value="recordForm.remark" :rows="2" placeholder="选填" />
      </Form.Item>
    </Form>
  </Spin>
</template>
