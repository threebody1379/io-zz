<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  ExpressOrderDTO,
  ExpressOrderUpsertParams,
  LogisticsSupplierDTO,
  TmsExpressOrderStatus,
  WebOption,
} from '#/api';

import { reactive, ref, watch } from 'vue';

import {
  Divider,
  Form,
  Input,
  InputNumber,
  message,
  Select,
} from 'ant-design-vue';

import {
  getExpressOrderDetailApi,
  getExpressOrderStatusOptions,
  getLogisticsSupplierListApi,
  tmsSupplierTypeName,
  upsertExpressOrderApi,
} from '#/api';

/** 编辑时的物流单 ID，不传或为空表示新增 */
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

const formRef = ref();
const supplierOptions = ref<{ label: string; value: number }[]>([]);
const statusOptions = ref<WebOption[]>([]);

const editForm = reactive<{
  freightAmount?: number;
  id?: number;
  orderNo?: string;
  quantity?: number;
  receiverAddress?: string;
  receiverName?: string;
  receiverPhone?: string;
  remark?: string;
  senderAddress?: string;
  senderName?: string;
  senderPhone?: string;
  status?: TmsExpressOrderStatus;
  supplierId?: number;
  trackingNo?: string;
  weight?: number;
}>({
  supplierId: undefined,
  trackingNo: undefined,
  orderNo: undefined,
  status: 'PENDING',
  senderName: undefined,
  senderPhone: undefined,
  senderAddress: undefined,
  receiverName: undefined,
  receiverPhone: undefined,
  receiverAddress: undefined,
  quantity: undefined,
  weight: undefined,
  freightAmount: undefined,
  remark: undefined,
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  supplierId: [{ required: true, message: '请选择承运商', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
};

function resetForm() {
  editForm.id = undefined;
  editForm.supplierId = undefined;
  editForm.trackingNo = undefined;
  editForm.orderNo = undefined;
  editForm.status = 'PENDING';
  editForm.senderName = undefined;
  editForm.senderPhone = undefined;
  editForm.senderAddress = undefined;
  editForm.receiverName = undefined;
  editForm.receiverPhone = undefined;
  editForm.receiverAddress = undefined;
  editForm.quantity = undefined;
  editForm.weight = undefined;
  editForm.freightAmount = undefined;
  editForm.remark = undefined;
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    loading.value = true;
    try {
      const [supplierList, statuses] = await Promise.all([
        getLogisticsSupplierListApi({ limitSize: 200 }),
        getExpressOrderStatusOptions(),
      ]);
      const suppliers = supplierList.filter(
        (item: LogisticsSupplierDTO) => item.id !== undefined,
      );
      supplierOptions.value = suppliers.map((item: LogisticsSupplierDTO) => ({
        label:
          suppliers.filter((e) => e.type === item.type).length > 1
            ? `${tmsSupplierTypeName(item.type)} #${item.id}`
            : tmsSupplierTypeName(item.type),
        value: item.id as number,
      }));
      statusOptions.value = statuses;
      if (!isEdit.value) {
        return;
      }
      const detail = await getExpressOrderDetailApi(id as number);
      fillForm(detail);
    } catch {
      message.error('物流单详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

function fillForm(detail: ExpressOrderDTO) {
  editForm.id = detail.id;
  editForm.supplierId = detail.supplierId;
  editForm.trackingNo = detail.trackingNo || undefined;
  editForm.orderNo = detail.orderNo || undefined;
  editForm.status = detail.status ?? 'PENDING';
  editForm.senderName = detail.senderName || undefined;
  editForm.senderPhone = detail.senderPhone || undefined;
  editForm.senderAddress = detail.senderAddress || undefined;
  editForm.receiverName = detail.receiverName || undefined;
  editForm.receiverPhone = detail.receiverPhone || undefined;
  editForm.receiverAddress = detail.receiverAddress || undefined;
  editForm.quantity = detail.quantity;
  editForm.weight = detail.weight;
  editForm.freightAmount = detail.freightAmount;
  editForm.remark = detail.remark || undefined;
}

/**
 * 组装提交参数：只传有值字段，空串/undefined 不传（避免 updateById 误清空）
 */
function buildParams(): ExpressOrderUpsertParams {
  const params: ExpressOrderUpsertParams = {
    status: editForm.status,
  };
  if (editForm.supplierId !== undefined) params.supplierId = editForm.supplierId;
  if (isEdit.value && editForm.id) {
    params.id = editForm.id;
  }
  const setIfPresent = (value: unknown) => (value !== undefined && value !== '' ? value : undefined);
  const trackingNo = setIfPresent(editForm.trackingNo);
  if (trackingNo !== undefined) params.trackingNo = trackingNo as string;
  const orderNo = setIfPresent(editForm.orderNo);
  if (orderNo !== undefined) params.orderNo = orderNo as string;
  const senderName = setIfPresent(editForm.senderName);
  if (senderName !== undefined) params.senderName = senderName as string;
  const senderPhone = setIfPresent(editForm.senderPhone);
  if (senderPhone !== undefined) params.senderPhone = senderPhone as string;
  const senderAddress = setIfPresent(editForm.senderAddress);
  if (senderAddress !== undefined) params.senderAddress = senderAddress as string;
  const receiverName = setIfPresent(editForm.receiverName);
  if (receiverName !== undefined) params.receiverName = receiverName as string;
  const receiverPhone = setIfPresent(editForm.receiverPhone);
  if (receiverPhone !== undefined) params.receiverPhone = receiverPhone as string;
  const receiverAddress = setIfPresent(editForm.receiverAddress);
  if (receiverAddress !== undefined) params.receiverAddress = receiverAddress as string;
  if (editForm.quantity !== undefined && editForm.quantity !== null)
    params.quantity = editForm.quantity;
  if (editForm.weight !== undefined && editForm.weight !== null)
    params.weight = editForm.weight;
  if (editForm.freightAmount !== undefined && editForm.freightAmount !== null)
    params.freightAmount = editForm.freightAmount;
  const remark = setIfPresent(editForm.remark);
  if (remark !== undefined) params.remark = remark as string;
  return params;
}

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 */
async function submit(): Promise<boolean> {
  try {
    await formRef.value?.validate();
  } catch {
    return false;
  }
  saving.value = true;
  try {
    await upsertExpressOrderApi(buildParams());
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
  <Form
    ref="formRef"
    :label-col="{ span: 5 }"
    :model="editForm"
    :rules="editRules"
    :wrapper-col="{ span: 19 }"
  >
    <Form.Item label="承运商" name="supplierId">
      <Select
        v-model:value="editForm.supplierId"
        :options="supplierOptions"
        placeholder="请选择承运商"
      />
    </Form.Item>
    <Form.Item label="运单号" name="trackingNo">
      <Input
        v-model:value="editForm.trackingNo"
        placeholder="承运商运单号，留空由发货时生成"
      />
    </Form.Item>
    <Form.Item label="关联订单号" name="orderNo">
      <Input v-model:value="editForm.orderNo" placeholder="关联电商订单号" />
    </Form.Item>
    <Form.Item label="状态" name="status">
      <Select
        v-model:value="editForm.status"
        :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
      />
    </Form.Item>

    <Divider orientation="left">发货信息</Divider>
    <Form.Item label="发货人" name="senderName">
      <Input v-model:value="editForm.senderName" placeholder="请输入发货人" />
    </Form.Item>
    <Form.Item label="发货电话" name="senderPhone">
      <Input v-model:value="editForm.senderPhone" placeholder="请输入发货电话" />
    </Form.Item>
    <Form.Item label="发货地址" name="senderAddress">
      <Input.TextArea v-model:value="editForm.senderAddress" :rows="2" placeholder="请输入发货地址" />
    </Form.Item>

    <Divider orientation="left">收货信息</Divider>
    <Form.Item label="收货人" name="receiverName">
      <Input v-model:value="editForm.receiverName" placeholder="请输入收货人" />
    </Form.Item>
    <Form.Item label="收货电话" name="receiverPhone">
      <Input v-model:value="editForm.receiverPhone" placeholder="请输入收货电话" />
    </Form.Item>
    <Form.Item label="收货地址" name="receiverAddress">
      <Input.TextArea v-model:value="editForm.receiverAddress" :rows="2" placeholder="请输入收货地址" />
    </Form.Item>

    <Divider orientation="left">计费信息</Divider>
    <Form.Item label="包裹件数" name="quantity">
      <InputNumber v-model:value="editForm.quantity" :min="0" class="w-full" placeholder="包裹件数" />
    </Form.Item>
    <Form.Item label="计费重量(kg)" name="weight">
      <InputNumber v-model:value="editForm.weight" :min="0" class="w-full" placeholder="计费重量" />
    </Form.Item>
    <Form.Item label="运费" name="freightAmount">
      <InputNumber v-model:value="editForm.freightAmount" :min="0" class="w-full" placeholder="运费" />
    </Form.Item>
    <Form.Item label="备注" name="remark">
      <Input.TextArea v-model:value="editForm.remark" :rows="2" placeholder="请输入备注" />
    </Form.Item>
  </Form>
</template>
