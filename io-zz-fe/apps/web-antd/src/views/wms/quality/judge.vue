<script setup lang="ts">
import type {
  WmsQualityActionParams,
  WmsQualityApprovalResult,
  WmsQualityDispositionDTO,
  WmsQualityDispositionType,
  WmsQualityInspectionResult,
  WmsQualityTaskDTO,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Form,
  Input,
  InputNumber,
  message,
  Radio,
  Select,
  Spin,
} from 'ant-design-vue';

import {
  disposeWmsQualityApi,
  executeWmsQualityApi,
  getWmsCoreLpnDetailApi,
  getWmsQualityDetailApi,
  getWmsQualityDispositionTypeOptions,
  getWmsQualityInspectionResultOptions,
  judgeWmsQualityApi,
  recheckWmsQualityApi,
} from '#/api';

const props = defineProps<{
  task: WmsQualityTaskDTO;
}>();

const emit = defineEmits<{
  success: [];
}>();

type ActionMode = 'DISPOSE' | 'EXECUTE' | 'JUDGE' | 'RECHECK';

const loading = ref(false);
const saving = ref(false);
const detail = ref<null | WmsQualityTaskDTO>(null);
const lpnVersion = ref<number>();

const inspectionResultOptions = ref<{ code: string; name: string }[]>([]);
const dispositionTypeOptions = ref<{ code: string; name: string }[]>([]);

const form = reactive<{
  action: ActionMode;
  approvalResult: WmsQualityApprovalResult;
  approveRemark?: string;
  basis?: string;
  defectDesc?: string;
  dispositionId?: number;
  failQty?: number;
  passQty?: number;
  qty?: number;
  reason?: string;
  relatedOrderNo?: string;
  remark?: string;
  result: WmsQualityInspectionResult;
  sampleQty?: number;
  type?: WmsQualityDispositionType;
}>({
  action: 'JUDGE',
  approvalResult: 'APPROVE',
  approveRemark: undefined,
  basis: undefined,
  defectDesc: undefined,
  dispositionId: undefined,
  failQty: undefined,
  passQty: undefined,
  qty: undefined,
  reason: undefined,
  relatedOrderNo: undefined,
  remark: undefined,
  result: 'PASS',
  sampleQty: undefined,
  type: 'RECHECK',
});

const currentTask = computed<WmsQualityTaskDTO>(
  () => detail.value ?? props.task,
);
const status = computed(() => currentTask.value.status ?? 'PENDING');
const round = computed(() => currentTask.value.round ?? 0);
const currentDispositions = computed(
  () => currentTask.value.dispositions ?? [],
);
/** HOLD 状态下可发起的再检验：已执行且尚未产出新检验记录的复检/挑选/返工处置 */
const recheckCandidates = computed(() =>
  currentDispositions.value.filter(
    (item) =>
      item.status === 'EXECUTED' &&
      item.resultInspectionId === undefined &&
      (item.type === 'RECHECK' ||
        item.type === 'SORT' ||
        item.type === 'REWORK'),
  ),
);
/** DISPOSING 状态下待执行的处置 */
const pendingDispositions = computed(() =>
  currentDispositions.value.filter((item) => item.status === 'PENDING'),
);
const selectedDisposition = computed(() =>
  currentDispositions.value.find(
    (item) => item.id === form.dispositionId,
  ),
);
/** 剩余冻结量：再检验 / 处置数量上限 */
const remainingQty = computed(() => {
  const freeze = currentTask.value.freeze;
  if (!freeze) return undefined;
  return Math.max(
    0,
    Number(freeze.freezeQty ?? 0) - Number(freeze.releasedQty ?? 0),
  );
});
const actionOptions = computed(() => {
  if (status.value === 'PENDING') {
    return [{ label: '初检判定', value: 'JUDGE' }];
  }
  if (status.value === 'DISPOSING') {
    return [{ label: '执行处置', value: 'EXECUTE' }];
  }
  if (status.value === 'HOLD') {
    const options: { label: string; value: ActionMode }[] = [
      { label: '申请不合格处置', value: 'DISPOSE' },
    ];
    if (recheckCandidates.value.length > 0) {
      options.unshift({ label: '发起再检验', value: 'RECHECK' });
    }
    return options;
  }
  return [];
});
const isRecheckMode = computed(() => form.action === 'RECHECK');
const isExecuteMode = computed(() => form.action === 'EXECUTE');
const needQty = computed(
  () =>
    (form.action === 'DISPOSE' && form.type !== 'RECHECK') ||
    (form.action === 'EXECUTE' &&
      selectedDisposition.value?.type !== undefined &&
      ['CONCESSION', 'RETURN', 'SCRAP'].includes(
        selectedDisposition.value.type,
      )),
);

function fmtQty(value?: null | number) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

function dispositionText(item: WmsQualityDispositionDTO) {
  const type = dispositionTypeOptions.value.find(
    (option) => option.code === item.type,
  )?.name ?? item.type ?? '-';
  return `#${item.id ?? '-'} ${type} ${fmtQty(item.qty)}`;
}

function resetModeFields() {
  form.approvalResult = 'APPROVE';
  form.approveRemark = undefined;
  form.basis = undefined;
  form.defectDesc = undefined;
  form.dispositionId = undefined;
  form.failQty = undefined;
  form.passQty = undefined;
  form.qty = undefined;
  form.reason = undefined;
  form.relatedOrderNo = undefined;
  form.remark = undefined;
  form.result = 'PASS';
  form.sampleQty = undefined;
  form.type = 'RECHECK';
}

function handleActionChange(value: unknown) {
  form.action = value as ActionMode;
  resetModeFields();
  if (form.action === 'RECHECK' && recheckCandidates.value.length > 0) {
    form.dispositionId = recheckCandidates.value[0]?.id;
  }
  if (form.action === 'EXECUTE' && pendingDispositions.value.length > 0) {
    form.dispositionId = pendingDispositions.value[0]?.id;
  }
}

function handleResultChange(value: unknown) {
  form.result = value as WmsQualityInspectionResult;
  if (form.result === 'PASS') {
    form.passQty = remainingQty.value;
    form.failQty = 0;
  } else if (form.result === 'FAIL') {
    form.passQty = 0;
    form.failQty = remainingQty.value;
  }
}

watch(
  () => props.task.id,
  async () => {
    detail.value = null;
    lpnVersion.value = undefined;
    resetModeFields();
    loading.value = true;
    try {
      const latest = await getWmsQualityDetailApi(props.task.id);
      detail.value = latest;
      form.action = latest.status === 'PENDING' ? 'JUDGE' : 'DISPOSE';
      if (latest.status === 'DISPOSING') form.action = 'EXECUTE';
      if (latest.status === 'HOLD' && recheckCandidates.value.length > 0) {
        form.action = 'RECHECK';
      }
      if (form.action === 'RECHECK' && recheckCandidates.value.length > 0) {
        form.dispositionId = recheckCandidates.value[0]?.id;
      }
      if (form.action === 'EXECUTE' && pendingDispositions.value.length > 0) {
        form.dispositionId = pendingDispositions.value[0]?.id;
      }
      if (latest.lpnId !== undefined) {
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

getWmsQualityInspectionResultOptions()
  .then((list) => {
    inspectionResultOptions.value = list;
  })
  .catch(() => {
    inspectionResultOptions.value = [];
  });
getWmsQualityDispositionTypeOptions()
  .then((list) => {
    dispositionTypeOptions.value = list;
  })
  .catch(() => {
    dispositionTypeOptions.value = [];
  });

/** 提交（由抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  const task = currentTask.value;
  const version = task.version ?? props.task.version;
  if (version === undefined) {
    message.error('缺少质检任务版本号，请刷新后重试');
    return false;
  }
  if (status.value === 'CLOSED') {
    message.error('当前任务已结案，无需继续处理');
    return false;
  }
  if (!form.action) {
    message.error('请先选择操作类型');
    return false;
  }

  if ((isRecheckMode.value || isExecuteMode.value) && !form.dispositionId) {
    message.error('请选择处置记录');
    return false;
  }
  if (
    isRecheckMode.value &&
    remainingQty.value !== undefined &&
    remainingQty.value <= 0
  ) {
    message.error('冻结单已全部解冻，无法再检验');
    return false;
  }

  const params: WmsQualityActionParams = {
    taskId: task.id,
    version,
    remark: form.remark?.trim() || undefined,
  };

  if (form.action === 'JUDGE') {
    if (!form.result) {
      message.error('请选择检验结论');
      return false;
    }
    params.result = form.result;
    params.sampleQty = form.sampleQty;
    params.basis = form.basis?.trim() || undefined;
    params.defectDesc = form.defectDesc?.trim() || undefined;
    if (form.result !== 'PASS') {
      if (lpnVersion.value === undefined) {
        message.error('未能获取 LPN 版本号，请刷新后重试');
        return false;
      }
      params.lpnVersion = lpnVersion.value;
      params.passQty = form.passQty;
      params.failQty = form.failQty;
    }
  } else if (form.action === 'RECHECK') {
    params.dispositionId = form.dispositionId;
    const disposition = selectedDisposition.value;
    params.dispositionVersion = disposition?.version;
    params.freezeVersion = task.freeze?.version;
    params.result = form.result;
    params.sampleQty = form.sampleQty;
    params.basis = form.basis?.trim() || undefined;
    params.defectDesc = form.defectDesc?.trim() || undefined;
    params.passQty = form.passQty;
    params.failQty = form.failQty;
  } else if (form.action === 'DISPOSE') {
    if (!form.type) {
      message.error('请选择处置类型');
      return false;
    }
    params.type = form.type;
    params.qty = form.qty;
    params.reason = form.reason?.trim() || undefined;
    params.relatedOrderNo = form.relatedOrderNo?.trim() || undefined;
  } else {
    const disposition = selectedDisposition.value;
    params.dispositionId = form.dispositionId;
    params.dispositionVersion = disposition?.version;
    params.approvalResult = form.approvalResult;
    params.approveRemark = form.approveRemark?.trim() || undefined;
    params.relatedOrderNo = form.relatedOrderNo?.trim() || undefined;
    if (
      form.approvalResult === 'APPROVE' &&
      disposition?.type !== 'RECHECK' &&
      disposition?.type !== 'SORT' &&
      disposition?.type !== 'REWORK'
    ) {
      params.freezeVersion = task.freeze?.version;
    }
  }

  saving.value = true;
  try {
    const api =
      form.action === 'JUDGE'
        ? judgeWmsQualityApi
        : form.action === 'RECHECK'
          ? recheckWmsQualityApi
          : form.action === 'DISPOSE'
            ? disposeWmsQualityApi
            : executeWmsQualityApi;
    await api(params);
    const labels: Record<ActionMode, string> = {
      JUDGE: '初检完成',
      RECHECK: '再检验完成',
      DISPOSE: '处置申请已提交',
      EXECUTE: '处置已执行',
    };
    message.success(labels[form.action]);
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
      v-if="status === 'CLOSED'"
      class="mb-4"
      message="当前任务已结案"
      :description="`结案方式：${currentTask.closeType ?? '-'}；不可再执行质检动作。`"
      show-icon
      type="warning"
    />
    <Alert
      v-else-if="status === 'HOLD'"
      class="mb-4"
      message="不合格品待处置"
      description="可发起复检 / 挑选 / 返工后再检验，也可申请退货 / 报废 / 让步接收；处置经审批执行后按结果解冻或维持冻结。"
      show-icon
      type="info"
    />
    <Alert
      v-else-if="status === 'DISPOSING'"
      class="mb-4"
      message="处置审批与执行"
      description="上层审批通过后在此回写结果；复检类处置执行后回到待处置，等待再检验；让步 / 退货 / 报废执行时解冻。"
      show-icon
      type="info"
    />
    <Alert
      v-else
      class="mb-4"
      message="确认初检结论？"
      description="合格直接结案；不合格按不合格数量冻结库存并进入待处置，部分合格仅冻结不合格部分。"
      show-icon
      type="info"
    />

    <div class="mb-4 grid grid-cols-2 gap-x-6 gap-y-3 text-sm">
      <div>
        <div class="text-xs text-muted-foreground">质检任务号</div>
        <div class="mt-1 break-all">{{ task.code || '-' }}</div>
      </div>
      <div>
        <div class="text-xs text-muted-foreground">当前状态 / 轮次</div>
        <div class="mt-1">{{ status }} / 第 {{ round }} 轮</div>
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
        <div class="text-xs text-muted-foreground">最新结论</div>
        <div class="mt-1">{{ task.result || '-' }}</div>
      </div>
      <div>
        <div class="text-xs text-muted-foreground">剩余冻结量</div>
        <div class="mt-1">{{ fmtQty(remainingQty) }}</div>
      </div>
    </div>

    <Form
      :label-col="{ span: 6 }"
      :model="form"
      :wrapper-col="{ span: 18 }"
    >
      <Form.Item label="操作类型">
        <Radio.Group
          :disabled="status === 'CLOSED'"
          :options="actionOptions"
          :value="form.action"
          option-type="button"
          button-style="solid"
          @change="handleActionChange"
        />
      </Form.Item>

      <template v-if="form.action === 'JUDGE' || form.action === 'RECHECK'">
        <Form.Item label="检验结论">
          <Select
            :options="inspectionResultOptions"
            :value="form.result"
            placeholder="请选择检验结论"
            @change="handleResultChange"
          />
        </Form.Item>
        <Form.Item v-if="form.result !== 'PASS'" label="不合格数量">
          <InputNumber
            v-model:value="form.failQty"
            :max="remainingQty"
            :min="0"
            :precision="3"
            class="w-full"
            placeholder="留空表示全部剩余冻结量"
          />
        </Form.Item>
        <Form.Item v-if="form.result !== 'PASS'" label="合格数量">
          <InputNumber
            v-model:value="form.passQty"
            :max="remainingQty"
            :min="0"
            :precision="3"
            class="w-full"
            placeholder="留空按剩余量减不合格量计算"
          />
        </Form.Item>
        <Form.Item label="抽检数量">
          <InputNumber
            v-model:value="form.sampleQty"
            :min="0.001"
            :precision="3"
            class="w-full"
            placeholder="请输入抽检数量"
          />
        </Form.Item>
        <Form.Item label="检验依据">
          <Input
            v-model:value="form.basis"
            placeholder="如：抽检 AQL 2.5 / 图纸版本"
          />
        </Form.Item>
        <Form.Item v-if="form.result !== 'PASS'" label="不良描述">
          <Input v-model:value="form.defectDesc" placeholder="请填写不良描述" />
        </Form.Item>
      </template>

      <template v-if="form.action === 'RECHECK'">
        <Form.Item label="关联处置">
          <Select
            v-model:value="form.dispositionId"
            :options="
              recheckCandidates.map((item) => ({
                label: dispositionText(item),
                value: item.id,
              }))
            "
            placeholder="请选择已执行的复检 / 挑选 / 返工处置"
          />
        </Form.Item>
      </template>

      <template v-else-if="form.action === 'DISPOSE'">
        <Form.Item label="处置类型">
          <Select
            v-model:value="form.type"
            :options="
              dispositionTypeOptions.map((item) => ({
                label: item.name,
                value: item.code,
              }))
            "
            placeholder="请选择处置类型"
          />
        </Form.Item>
        <Form.Item label="处置数量">
          <InputNumber
            v-model:value="form.qty"
            :max="remainingQty"
            :min="0.001"
            :precision="3"
            class="w-full"
            placeholder="留空表示全部剩余冻结量"
          />
        </Form.Item>
        <Form.Item label="处置原因">
          <Input
            v-model:value="form.reason"
            placeholder="如：复检仍不合格，退供应商"
          />
        </Form.Item>
        <Form.Item label="关联单号">
          <Input
            v-model:value="form.relatedOrderNo"
            placeholder="上层退货 / 报废单据号（可后补）"
          />
        </Form.Item>
      </template>

      <template v-else>
        <Form.Item label="待执行处置">
          <Select
            v-model:value="form.dispositionId"
            :options="
              pendingDispositions.map((item) => ({
                label: dispositionText(item),
                value: item.id,
              }))
            "
            placeholder="请选择待执行的处置记录"
          />
        </Form.Item>
        <Form.Item label="审批结果">
          <Radio.Group
            v-model:value="form.approvalResult"
            :options="[
              { label: '通过', value: 'APPROVE' },
              { label: '驳回', value: 'REJECT' },
            ]"
            option-type="button"
            button-style="solid"
          />
        </Form.Item>
        <Form.Item label="审批意见">
          <Input v-model:value="form.approveRemark" placeholder="请输入审批意见" />
        </Form.Item>
        <Form.Item
          v-if="form.approvalResult === 'APPROVE' && needQty"
          label="关联单号"
        >
          <Input
            v-model:value="form.relatedOrderNo"
            placeholder="退货 / 报废单据号"
          />
        </Form.Item>
      </template>

      <Form.Item label="备注">
        <Input v-model:value="form.remark" placeholder="请输入备注" />
      </Form.Item>
    </Form>
    <div v-if="isRecheckMode" class="text-xs text-text-tertiary">
      再检验结论可为合格 / 部分合格 / 仍不合格；仍不合格将维持冻结并回到待处置，可继续申请退货 / 报废等处置。
    </div>
  </Spin>
</template>
