<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type { MemberAccountAction, MemberAccountDTO, WebOption } from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Alert, Form, Input, InputNumber, message, Select, Spin, Textarea } from 'ant-design-vue';

import {
  getMemberAccountActionOptions,
  MEMBER_ACCOUNT_TYPE_UNIT,
  processMemberAccountApi,
} from '#/api';

const props = defineProps<{
  /** 交易目标账户 */
  account?: MemberAccountDTO;
}>();

const emit = defineEmits<{
  /** 交易成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

const saving = ref(false);
const editFormRef = ref();

const editForm = reactive<{
  action?: MemberAccountAction;
  amount?: number;
  bizNo: string;
  bizType: string;
  remark: string;
  summary: string;
}>({
  action: undefined,
  amount: undefined,
  bizType: '',
  bizNo: '',
  summary: '',
  remark: '',
});

/** 账户金额单位：BALANCE-元 / POINTS-个 */
const unit = computed(() =>
  props.account?.type ? MEMBER_ACCOUNT_TYPE_UNIT[props.account.type] : '',
);
/** 积分账户不允许小数，余额保留 2 位 */
const precision = computed(() => (props.account?.type === 'BALANCE' ? 2 : 0));
/** 最小交易额：余额 0.01 元、积分 1 个 */
const minAmount = computed(() => (props.account?.type === 'BALANCE' ? 0.01 : 1));

const editRules = computed<Record<string, RuleObject | RuleObject[]>>(() => ({
  action: [{ required: true, message: '请选择交易动作', trigger: 'change' }],
  amount: [
    { required: true, message: '请输入交易金额', trigger: 'blur' },
    {
      type: 'number',
      min: minAmount.value,
      message: `交易金额必须大于等于 ${minAmount.value}`,
      trigger: 'blur',
    },
  ],
}));

const actionOptions = ref<WebOption[]>([]);

/** 账户切换时重置表单 */
watch(
  () => props.account,
  () => {
    editForm.action = undefined;
    editForm.amount = undefined;
    editForm.bizType = '';
    editForm.bizNo = '';
    editForm.summary = '';
    editForm.remark = '';
  },
);

getMemberAccountActionOptions().then((options) => {
  actionOptions.value = options;
});

/**
 * 提交账户交易
 * @returns 是否交易成功（校验失败或接口异常返回 false）
 */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  if (!props.account?.id) {
    message.error('账户不存在');
    return false;
  }
  saving.value = true;
  try {
    await processMemberAccountApi({
      accountId: props.account.id,
      action: editForm.action as MemberAccountAction,
      amount: editForm.amount as number,
      bizType: editForm.bizType,
      bizNo: editForm.bizNo,
      summary: editForm.summary,
      remark: editForm.remark,
    });
    message.success('交易成功');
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
      message="交易说明"
      show-icon
      type="info"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>增加：总金额与可用金额增加；扣减：总金额与可用金额扣减。</li>
          <li>冻结：可用金额转冻结金额；取消冻结：冻结金额转可用金额。</li>
          <li>金额恒为正数；冻结/扣减需账户有足够的可用或冻结金额。</li>
          <li>单位随账户类型：余额为元（2 位小数）、积分为个（整数）。</li>
          <li>业务类型 + 业务单号用于幂等校验：同一账户同一业务单只会入账一次。</li>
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
      <Form.Item label="交易动作" name="action">
        <Select
          v-model:value="editForm.action"
          :options="actionOptions.map((item) => ({ label: item.name, value: item.code }))"
          placeholder="请选择交易动作"
        />
      </Form.Item>
      <Form.Item label="交易金额" name="amount">
        <InputNumber
          v-model:value="editForm.amount"
          :min="minAmount"
          :precision="precision"
          :addon-after="unit"
          class="w-full"
          placeholder="请输入交易金额"
        />
      </Form.Item>
      <Form.Item label="业务类型" name="bizType">
        <Input v-model:value="editForm.bizType" placeholder="选填，如 order / checkin" />
      </Form.Item>
      <Form.Item label="业务单号" name="bizNo">
        <Input v-model:value="editForm.bizNo" placeholder="选填，如订单号（幂等校验用）" />
      </Form.Item>
      <Form.Item label="摘要" name="summary">
        <Input v-model:value="editForm.summary" placeholder="选填" />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Textarea v-model:value="editForm.remark" :rows="3" placeholder="选填" />
      </Form.Item>
    </Form>
  </Spin>
</template>
