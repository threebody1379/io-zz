<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { OrderStatus, WebOption, OrderItemDTO } from '#/api';

import { reactive, ref, watch } from 'vue';

import { Alert, Button, Form, Input, InputNumber, message, Select, Space, Spin, Table } from 'ant-design-vue';

import {
  getOrderDetailApi,
  getOrderStatusOptions,
  upsertOrderApi,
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
  orderNo?: string;
  memberId?: number;
  memberName?: string;
  totalAmount?: number;
  payAmount?: number;
  orderStatus?: OrderStatus;
  receiverName?: string;
  receiverPhone?: string;
  receiverAddress?: string;
}>({
  orderNo: '',
  memberId: undefined,
  memberName: '',
  totalAmount: 0,
  payAmount: 0,
  orderStatus: 'PENDING',
  receiverName: '',
  receiverPhone: '',
  receiverAddress: '',
});

/** 订单项子表（全量覆盖） */
const items = ref<OrderItemDTO[]>([]);

const editRules: Record<string, RuleObject | RuleObject[]> = {
  orderStatus: [{ required: true, message: '请选择订单状态', trigger: 'change' }],
};

const statusOptions = ref<WebOption[]>([]);

const itemColumns = [
  { dataIndex: 'productName', key: 'productName', title: '商品名称' },
  { dataIndex: 'skuCode', key: 'skuCode', title: 'SKU 编码' },
  { dataIndex: 'price', key: 'price', title: '单价' },
  { dataIndex: 'quantity', key: 'quantity', title: '数量' },
  { dataIndex: 'amount', key: 'amount', title: '小计' },
  { dataIndex: 'operation', key: 'operation', title: '操作', width: 80 },
];

function resetForm() {
  editForm.id = undefined;
  editForm.orderNo = '';
  editForm.memberId = undefined;
  editForm.memberName = '';
  editForm.totalAmount = 0;
  editForm.payAmount = 0;
  editForm.orderStatus = 'PENDING';
  editForm.receiverName = '';
  editForm.receiverPhone = '';
  editForm.receiverAddress = '';
  items.value = [];
}

function addItem() {
  items.value.push({
    productName: '',
    skuCode: '',
    price: 0,
    quantity: 1,
    amount: 0,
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
      const detail = await getOrderDetailApi(id as number);
      editForm.id = detail.id;
      editForm.orderNo = detail.orderNo ?? '';
      editForm.memberId = detail.memberId;
      editForm.memberName = detail.memberName ?? '';
      editForm.totalAmount = detail.totalAmount ?? 0;
      editForm.payAmount = detail.payAmount ?? 0;
      editForm.orderStatus = detail.orderStatus ?? 'PENDING';
      editForm.receiverName = detail.receiverName ?? '';
      editForm.receiverPhone = detail.receiverPhone ?? '';
      editForm.receiverAddress = detail.receiverAddress ?? '';
      items.value = (detail.items ?? []).map((e) => ({ ...e }));
    } catch {
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getOrderStatusOptions().then((options) => {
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
    await upsertOrderApi({
      orderNo: editForm.orderNo,
      memberId: editForm.memberId,
      memberName: editForm.memberName,
      totalAmount: editForm.totalAmount,
      payAmount: editForm.payAmount,
      orderStatus: editForm.orderStatus,
      receiverName: editForm.receiverName,
      receiverPhone: editForm.receiverPhone,
      receiverAddress: editForm.receiverAddress,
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
      message="订单说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>订单项为下单时快照，全量覆盖（传空数组表示清空）。</li>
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
      <Form.Item label="订单号" name="orderNo">
        <Input v-model:value="editForm.orderNo" placeholder="请输入订单号" />
      </Form.Item>
      <Form.Item label="会员ID" name="memberId">
        <InputNumber v-model:value="editForm.memberId" :min="0" class="w-full" />
      </Form.Item>
      <Form.Item label="会员名称" name="memberName">
        <Input v-model:value="editForm.memberName" placeholder="请输入会员名称" />
      </Form.Item>
      <Form.Item label="总金额" name="totalAmount">
        <InputNumber v-model:value="editForm.totalAmount" :min="0" :precision="2" class="w-full" />
      </Form.Item>
      <Form.Item label="实付金额" name="payAmount">
        <InputNumber v-model:value="editForm.payAmount" :min="0" :precision="2" class="w-full" />
      </Form.Item>
      <Form.Item label="订单状态" name="orderStatus">
        <Select
          v-model:value="editForm.orderStatus"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="收货人" name="receiverName">
        <Input v-model:value="editForm.receiverName" placeholder="请输入收货人" />
      </Form.Item>
      <Form.Item label="收货电话" name="receiverPhone">
        <Input v-model:value="editForm.receiverPhone" placeholder="请输入收货电话" />
      </Form.Item>
      <Form.Item label="收货地址" name="receiverAddress">
        <Input v-model:value="editForm.receiverAddress" type="textarea" :rows="2" placeholder="请输入收货地址" />
      </Form.Item>
    </Form>

    <div class="mb-2 flex items-center justify-between">
      <span class="text-sm font-semibold">订单项</span>
      <Button size="small" type="primary" @click="addItem">新增订单项</Button>
    </div>
    <Table
      :columns="itemColumns"
      :data-source="items"
      :pagination="false"
      row-key="id"
      size="small"
    >
      <template #bodyCell="{ column, record, index }">
        <template v-if="column.key === 'productName'">
          <Input v-model:value="(record as OrderItemDTO).productName" size="small" />
        </template>
        <template v-if="column.key === 'skuCode'">
          <Input v-model:value="(record as OrderItemDTO).skuCode" size="small" />
        </template>
        <template v-if="column.key === 'price'">
          <InputNumber v-model:value="(record as OrderItemDTO).price" :min="0" :precision="2" size="small" class="w-full" />
        </template>
        <template v-if="column.key === 'quantity'">
          <InputNumber v-model:value="(record as OrderItemDTO).quantity" :min="0" size="small" class="w-full" />
        </template>
        <template v-if="column.key === 'amount'">
          <InputNumber v-model:value="(record as OrderItemDTO).amount" :min="0" :precision="2" size="small" class="w-full" />
        </template>
        <template v-if="column.key === 'operation'">
          <Button size="small" type="link" danger @click="removeItem(index as number)">删除</Button>
        </template>
      </template>
    </Table>
  </Spin>
</template>
