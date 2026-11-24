<script setup lang="ts">
import type {
  WmsQualityJudgeParams,
  WmsQualityResult,
  WmsQualityTaskDTO,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Alert, Form, Input, message, Select, Spin } from 'ant-design-vue';

import {
  getWmsCoreLpnDetailApi,
  getWmsQualityDetailApi,
  judgeWmsQualityApi,
} from '#/api';

const props = defineProps<{
  task: WmsQualityTaskDTO;
}>();

const emit = defineEmits<{
  success: [];
}>();

const loading = ref(false);
const saving = ref(false);
const detail = ref<null | WmsQualityTaskDTO>(null);
const lpnVersion = ref<number>();

const form = reactive<{
  passed: 'FAIL' | 'PASS';
  remark?: string;
}>({
  passed: 'PASS',
  remark: undefined,
});

const currentResult = computed<undefined | WmsQualityResult>(
  () => detail.value?.result ?? props.task.result,
);
const isRecheck = computed(() => currentResult.value === 'FAIL');
const canFail = computed(
  () => currentResult.value === 'PENDING' && !!detail.value?.lpnId,
);
const resultOptions = computed(() =>
  isRecheck.value
    ? [{ label: '合格（复检通过）', value: 'PASS' }]
    : [
        { label: '合格', value: 'PASS' },
        { label: '不合格', value: 'FAIL' },
      ],
);

function fmtQty(value?: null | number) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function remainingQty() {
  const freeze = detail.value?.freeze;
  if (!freeze) return '-';
  return fmtQty(
    Math.max(
      0,
      Number(freeze.freezeQty ?? 0) - Number(freeze.releasedQty ?? 0),
    ),
  );
}

watch(
  () => props.task.id,
  async () => {
    detail.value = null;
    lpnVersion.value = undefined;
    form.passed = 'PASS';
    form.remark = undefined;
    loading.value = true;
    try {
      const latest = await getWmsQualityDetailApi(props.task.id);
      detail.value = latest;
      form.passed = 'PASS';
      if (latest.result === 'PENDING' && latest.lpnId !== undefined) {
        try {
          const lpn = await getWmsCoreLpnDetailApi(latest.lpnId);
          lpnVersion.value = lpn.version;
        } catch {
          lpnVersion.value = undefined;
        }
      }
    } catch {
      message.error('质检任务详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 提交（由抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  const task = detail.value ?? props.task;
  const version = task.version ?? props.task.version;
  if (version === undefined) {
    message.error('缺少质检任务版本号，请刷新后重试');
    return false;
  }
  if (currentResult.value === 'PASS') {
    message.error('当前任务已判定合格，无需重复判定');
    return false;
  }
  if (form.passed === 'FAIL' && !canFail.value) {
    message.error('当前任务未绑定 LPN，无法按不合格冻结库存');
    return false;
  }

  const params: WmsQualityJudgeParams = {
    taskId: task.id,
    version,
    passed: form.passed === 'PASS',
    remark: form.remark?.trim() || undefined,
  };
  if (!isRecheck.value && !params.passed) {
    if (lpnVersion.value === undefined) {
      message.error('未能获取 LPN 版本号，请刷新后重试');
      return false;
    }
    params.lpnVersion = lpnVersion.value;
  }
  if (isRecheck.value) {
    const freeze = task.freeze;
    if (!freeze || freeze.version === undefined) {
      message.error('冻结单信息不完整，无法复检解冻');
      return false;
    }
    const remaining =
      Number(freeze.freezeQty ?? 0) - Number(freeze.releasedQty ?? 0);
    if (remaining <= 0) {
      message.error('冻结单已全部解冻，无需重复复检');
      return false;
    }
    params.freezeVersion = freeze.version;
  }

  saving.value = true;
  try {
    await judgeWmsQualityApi(params);
    message.success(isRecheck.value ? '复检成功' : '判定成功');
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
      v-if="currentResult === 'PASS'"
      class="mb-4"
      message="当前任务已判定合格"
      description="合格任务不可再次判定或编辑。"
      show-icon
      type="warning"
    />
    <Alert
      v-else-if="isRecheck"
      class="mb-4"
      message="按冻结单剩余量复检解冻"
      description="复检合格后将冻结单剩余数量解冻，任务转为合格；冻结单与 LPN 版本号由后端 CAS 校验。"
      show-icon
      type="info"
    />
    <Alert
      v-else
      class="mb-4"
      message="确认质检结论？"
      description="判定不合格将按待检数量生成冻结单；判定合格仅更新任务结果，不产生库存流水。"
      show-icon
      type="info"
    />

    <div class="mb-4 grid grid-cols-2 gap-x-6 gap-y-3 text-sm">
      <div>
        <div class="text-xs text-muted-foreground">质检任务号</div>
        <div class="mt-1 break-all">{{ task.code || '-' }}</div>
      </div>
      <div>
        <div class="text-xs text-muted-foreground">待检数量</div>
        <div class="mt-1">{{ fmtQty(task.checkQty) }}</div>
      </div>
      <div>
        <div class="text-xs text-muted-foreground">LPN</div>
        <div class="mt-1 break-all">{{ task.lpnCode || '-' }}</div>
      </div>
      <div>
        <div class="text-xs text-muted-foreground">
          {{ isRecheck ? '剩余冻结量' : '关联冻结单' }}
        </div>
        <div class="mt-1 break-all">
          {{ isRecheck ? remainingQty() : detail?.freeze?.code || '-' }}
        </div>
      </div>
    </div>

    <Form
      :label-col="{ span: 5 }"
      :model="form"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item label="判定结论">
        <Select
          v-model:value="form.passed"
          :options="resultOptions"
          :disabled="isRecheck || currentResult === 'PASS'"
        />
      </Form.Item>
      <Form.Item label="备注">
        <Input
          v-model:value="form.remark"
          :placeholder="form.passed === 'FAIL' ? '请填写不合格原因' : '请输入备注'"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
