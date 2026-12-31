<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';
import type { SelectValue } from 'ant-design-vue/es/select';

import type {
  WmsOutboundAction,
  WmsOutboundCheckTaskDTO,
  WmsOutboundOrderDTO,
  WmsOutboundPickTaskDTO,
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
} from 'ant-design-vue';

import {
  allocateWmsOutboundApi,
  cancelWmsOutboundApi,
  checkWmsOutboundApi,
  completeWmsOutboundApi,
  getWmsOutboundDetailApi,
  pickWmsOutboundApi,
  shipWmsOutboundApi,
} from '#/api';

const props = defineProps<{
  action: WmsOutboundAction;
  order: WmsOutboundOrderDTO;
}>();

const emit = defineEmits<{
  success: [];
}>();

const ACTION_TEXT: Record<WmsOutboundAction, string> = {
  allocate: '分配',
  cancel: '取消',
  check: '复核',
  complete: '完成',
  pick: '拣货',
  ship: '发货',
};

const loading = ref(false);
const saving = ref(false);
const formRef = ref();
const detail = ref<null | WmsOutboundOrderDTO>(null);

const pickForm = reactive<{
  qty?: number;
  remark?: string;
  taskId?: number;
}>({
  qty: undefined,
  remark: undefined,
  taskId: undefined,
});

const checkForm = reactive<{
  passed: 'FAIL' | 'PASS';
  qty?: number;
  remark?: string;
  taskId?: number;
}>({
  passed: 'PASS',
  qty: undefined,
  remark: undefined,
  taskId: undefined,
});

const availablePickTasks = computed(() =>
  (detail.value?.pickTasks ?? []).filter(
    (task) => task.status === 'PENDING' || task.status === 'PICKING',
  ),
);

const availableCheckTasks = computed(() =>
  (detail.value?.checkTasks ?? []).filter(
    (task) =>
      task.status === 'PENDING' ||
      task.status === 'CHECKING' ||
      task.status === 'FAILED',
  ),
);

const selectedPickTask = computed(() =>
  availablePickTasks.value.find((task) => task.id === pickForm.taskId),
);

const selectedCheckTask = computed(() =>
  availableCheckTasks.value.find((task) => task.id === checkForm.taskId),
);

const rules = computed(() => {
  const result: Record<string, RuleObject | RuleObject[]> = {};
  if (props.action === 'pick') {
    result.taskId = [
      { required: true, message: '请选择拣货任务', trigger: 'change' },
    ];
  }
  if (props.action === 'check') {
    result.taskId = [
      { required: true, message: '请选择复核任务', trigger: 'change' },
    ];
  }
  return result;
});

function fmtQty(value?: null | number) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function remainingOf(task?: WmsOutboundCheckTaskDTO | WmsOutboundPickTaskDTO) {
  if (!task) return 0;
  if ('pickQty' in task) {
    return Math.max(0, Number(task.pickQty ?? 0) - Number(task.pickedQty ?? 0));
  }
  const checkTask = task as WmsOutboundCheckTaskDTO;
  return Math.max(
    0,
    Number(checkTask.checkQty ?? 0) - Number(checkTask.checkedQty ?? 0),
  );
}

function pickTaskLabel(task: WmsOutboundPickTaskDTO) {
  return `${task.code || `拣货任务-${task.id}`} · ${task.skuName || task.skuCode || '-'} · ${task.locationCode || '-'} · 待拣 ${fmtQty(remainingOf(task))}`;
}

function checkTaskLabel(task: WmsOutboundCheckTaskDTO) {
  return `${task.code || `复核任务-${task.id}`} · ${task.skuName || task.skuCode || '-'} · ${task.lpnCode || '-'} · 待复核 ${fmtQty(remainingOf(task))}`;
}

function handlePickTaskChange(value: SelectValue) {
  pickForm.taskId = typeof value === 'number' ? value : undefined;
  pickForm.qty = selectedPickTask.value
    ? remainingOf(selectedPickTask.value)
    : undefined;
}

function handleCheckTaskChange(value: SelectValue) {
  checkForm.taskId = typeof value === 'number' ? value : undefined;
  checkForm.qty = selectedCheckTask.value
    ? remainingOf(selectedCheckTask.value)
    : undefined;
}

watch(
  () => props.order.id,
  async () => {
    loading.value = true;
    detail.value = null;
    pickForm.taskId = undefined;
    pickForm.qty = undefined;
    pickForm.remark = undefined;
    checkForm.taskId = undefined;
    checkForm.qty = undefined;
    checkForm.remark = undefined;
    checkForm.passed = 'PASS';
    try {
      detail.value = await getWmsOutboundDetailApi(props.order.id);
      if (props.action === 'pick') {
        const first = availablePickTasks.value[0];
        pickForm.taskId = first?.id;
        pickForm.qty = first ? remainingOf(first) : undefined;
      }
      if (props.action === 'check') {
        const first = availableCheckTasks.value[0];
        checkForm.taskId = first?.id;
        checkForm.qty = first ? remainingOf(first) : undefined;
      }
    } catch {
      message.error('出库单详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 提交（由抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  const orderId = props.order.id;
  const version = detail.value?.version ?? props.order.version;
  saving.value = true;
  try {
    if (
      props.action === 'allocate' ||
      props.action === 'ship' ||
      props.action === 'complete' ||
      props.action === 'cancel'
    ) {
      if (version === undefined) {
        message.error('缺少出库单版本号，请刷新后重试');
        return false;
      }
      const params = { orderId, version };
      if (props.action === 'allocate') await allocateWmsOutboundApi(params);
      if (props.action === 'ship') await shipWmsOutboundApi(params);
      if (props.action === 'complete') await completeWmsOutboundApi(params);
      if (props.action === 'cancel') await cancelWmsOutboundApi(params);
    } else {
      try {
        await formRef.value?.validate();
      } catch {
        return false;
      }
      if (props.action === 'pick') {
        const task = selectedPickTask.value;
        if (!task) {
          message.error('请选择拣货任务');
          return false;
        }
        const remaining = remainingOf(task);
        if (pickForm.qty !== undefined && pickForm.qty <= 0) {
          message.error('拣货数量必须大于 0');
          return false;
        }
        if (pickForm.qty !== undefined && pickForm.qty > remaining) {
          message.error(`本次拣货不能超过剩余量 ${fmtQty(remaining)}`);
          return false;
        }
        await pickWmsOutboundApi({
          orderId,
          taskId: task.id,
          qty: pickForm.qty || undefined,
          taskVersion: task.version,
          remark: pickForm.remark?.trim() || undefined,
        });
      } else {
        const task = selectedCheckTask.value;
        if (!task) {
          message.error('请选择复核任务');
          return false;
        }
        const remaining = remainingOf(task);
        if (checkForm.passed === 'PASS' && checkForm.qty !== undefined) {
          if (checkForm.qty <= 0) {
            message.error('复核数量必须大于 0');
            return false;
          }
          if (checkForm.qty > remaining) {
            message.error(`本次复核不能超过剩余量 ${fmtQty(remaining)}`);
            return false;
          }
        }
        await checkWmsOutboundApi({
          orderId,
          taskId: task.id,
          passed: checkForm.passed === 'PASS',
          qty: checkForm.passed === 'PASS' ? checkForm.qty : undefined,
          taskVersion: task.version,
          remark: checkForm.remark?.trim() || undefined,
        });
      }
    }
    message.success(`${ACTION_TEXT[props.action]}成功`);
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
      v-if="action === 'allocate'"
      message="确认分配库存？"
      description="单据将从「已创建」推进到「已分配」；系统按 FEFO 选型预占库存并生成拣货任务。"
      show-icon
      type="info"
    />
    <Alert
      v-else-if="action === 'pick'"
      message="按拣货任务确认拣货"
      description="可部分拣货；拣完后自动生成复核任务，本动作不直接扣减库存。"
      show-icon
      type="info"
    />
    <Alert
      v-else-if="action === 'check'"
      message="按复核任务确认复核"
      description="复核不通过仅记录结果、打回重拣；全部复核通过后才能发货。"
      show-icon
      type="info"
    />
    <Alert
      v-else-if="action === 'ship'"
      message="确认发货？"
      description="按复核通过量扣减锁定库存并写 ORDER_SHIP 流水，单据推进到「已发货」。"
      show-icon
      type="warning"
    />
    <Alert
      v-else-if="action === 'complete'"
      message="确认完成出库？"
      description="发货后且无剩余锁定库存时推进到「已完成」。"
      show-icon
      type="info"
    />
    <Alert
      v-else-if="action === 'cancel'"
      message="确认取消出库单？"
      description="仅未拣货的单据可以取消；已分配库存将自动释放。取消后不可再拣货。"
      show-icon
      type="warning"
    />
    <div class="mt-3 text-sm text-text-tertiary">
      单据：{{ order.code || '-' }}
    </div>

    <Form
      v-if="action === 'pick'"
      ref="formRef"
      :label-col="{ span: 5 }"
      :model="pickForm"
      :rules="rules"
      :wrapper-col="{ span: 19 }"
      class="mt-4"
    >
      <Form.Item label="拣货任务" name="taskId">
        <Select
          :options="
            availablePickTasks.map((task) => ({
              label: pickTaskLabel(task),
              value: task.id,
            }))
          "
          :value="pickForm.taskId"
          placeholder="请选择拣货任务"
          show-search
          @change="handlePickTaskChange"
        />
      </Form.Item>
      <Form.Item label="待拣数量">
        <div class="text-sm">
          {{ fmtQty(selectedPickTask ? remainingOf(selectedPickTask) : 0) }}
        </div>
      </Form.Item>
      <Form.Item label="本次拣货数量" name="qty">
        <InputNumber
          v-model:value="pickForm.qty"
          :max="selectedPickTask ? remainingOf(selectedPickTask) : undefined"
          :min="0.001"
          :precision="3"
          class="w-full"
          placeholder="留空表示拣完该任务剩余量"
        />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input v-model:value="pickForm.remark" placeholder="请输入备注" />
      </Form.Item>
    </Form>

    <Form
      v-else-if="action === 'check'"
      ref="formRef"
      :label-col="{ span: 5 }"
      :model="checkForm"
      :rules="rules"
      :wrapper-col="{ span: 19 }"
      class="mt-4"
    >
      <Form.Item label="复核任务" name="taskId">
        <Select
          :options="
            availableCheckTasks.map((task) => ({
              label: checkTaskLabel(task),
              value: task.id,
            }))
          "
          :value="checkForm.taskId"
          placeholder="请选择复核任务"
          show-search
          @change="handleCheckTaskChange"
        />
      </Form.Item>
      <Form.Item label="复核结果" name="passed">
        <Select
          v-model:value="checkForm.passed"
          :options="[
            { label: '复核通过', value: 'PASS' },
            { label: '复核不通过', value: 'FAIL' },
          ]"
        />
      </Form.Item>
      <Form.Item v-if="checkForm.passed === 'PASS'" label="待复核数量">
        <div class="text-sm">
          {{ fmtQty(selectedCheckTask ? remainingOf(selectedCheckTask) : 0) }}
        </div>
      </Form.Item>
      <Form.Item
        v-if="checkForm.passed === 'PASS'"
        label="本次复核数量"
        name="qty"
      >
        <InputNumber
          v-model:value="checkForm.qty"
          :max="selectedCheckTask ? remainingOf(selectedCheckTask) : undefined"
          :min="0.001"
          :precision="3"
          class="w-full"
          placeholder="留空表示复核完该任务剩余量"
        />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input
          v-model:value="checkForm.remark"
          placeholder="复核不通过时请填写原因"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
