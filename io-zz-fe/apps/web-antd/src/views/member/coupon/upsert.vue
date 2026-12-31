<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  CouponSource,
  CouponStatus,
  CouponType,
  MemberCouponDTO,
  WebOption,
} from '#/api/member';

import { reactive, ref, watch } from 'vue';

import {
  DatePicker,
  Form,
  Input,
  message,
  Select,
  Spin,
  Textarea,
} from 'ant-design-vue';

import {
  getCouponStatusOptions,
  getMemberCouponDetailApi,
  upsertMemberCouponApi,
} from '#/api/member';
import { DATE_TIME_FORMAT_ISO, formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  success: [];
}>();

const loading = ref(false);
const saving = ref(false);
const editFormRef = ref();

/** 只读快照（发放时固化，不允许修改） */
const snapshot = reactive<{
  code?: string;
  memberId?: number;
  name?: string;
  source?: CouponSource;
  type?: CouponType;
}>({});

const editForm = reactive<{
  expireTime?: string;
  id?: number;
  remark?: string;
  status?: CouponStatus;
  summary?: string;
}>({});

const statusOptions = ref<WebOption[]>([]);

const editRules: Record<string, RuleObject[]> = {
  status: [{ required: true, message: '请选择券状态', trigger: 'change' }],
};

function normalizeIso(value?: string) {
  return value ? value.replace(' ', 'T') : undefined;
}

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      loading.value = false;
      return;
    }
    loading.value = true;
    try {
      const detail: MemberCouponDTO = await getMemberCouponDetailApi(
        id,
        false,
        false,
      );
      snapshot.code = detail.code;
      snapshot.name = detail.name;
      snapshot.memberId = detail.memberId;
      snapshot.type = detail.type;
      snapshot.source = detail.source;
      editForm.id = detail.id;
      editForm.status = detail.status;
      editForm.expireTime = normalizeIso(detail.expireTime);
      editForm.summary = detail.summary ?? undefined;
      editForm.remark = detail.remark ?? undefined;
    } catch {
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getCouponStatusOptions().then((options) => {
  statusOptions.value = options;
});

/** 提交修改（由抽屉底栏按钮调用） */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }

  // updateById 忽略 null：清空这些字段必须显式声明
  const updateNullFields: string[] = [];
  if (!editForm.expireTime) updateNullFields.push('expireTime');
  if (!editForm.summary) updateNullFields.push('summary');
  if (!editForm.remark) updateNullFields.push('remark');

  saving.value = true;
  try {
    await upsertMemberCouponApi({
      id: editForm.id as number,
      status: editForm.status,
      ...(editForm.expireTime ? { expireTime: editForm.expireTime } : {}),
      ...(editForm.summary ? { summary: editForm.summary } : {}),
      ...(editForm.remark ? { remark: editForm.remark } : {}),
      updateNullFields,
    });
    message.success('修改成功');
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
      ref="editFormRef"
      :label-col="{ span: 7 }"
      label-wrap
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 17 }"
    >
      <Form.Item label="券码">
        <Input :value="snapshot.code" disabled />
      </Form.Item>
      <Form.Item label="券名称">
        <Input :value="snapshot.name" disabled />
      </Form.Item>
      <Form.Item label="所属会员">
        <Input
          :value="snapshot.memberId ? `会员#${snapshot.memberId}` : '-'"
          disabled
        />
      </Form.Item>
      <Form.Item label="券类型">
        <Input :value="snapshot.type ?? '-'" disabled />
      </Form.Item>
      <Form.Item label="发放来源">
        <Input :value="snapshot.source ?? '-'" disabled />
      </Form.Item>

      <Form.Item label="券状态" name="status">
        <Select
          v-model:value="editForm.status"
          :options="
            statusOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
          placeholder="请选择券状态"
        />
      </Form.Item>
      <Form.Item label="失效时间" name="expireTime" extra="留空表示长期有效">
        <DatePicker
          v-model:value="editForm.expireTime"
          class="w-full"
          placeholder="请选择失效时间"
          show-time
          :value-format="DATE_TIME_FORMAT_ISO"
        />
      </Form.Item>
      <Form.Item label="摘要" name="summary">
        <Textarea
          v-model:value="editForm.summary"
          :rows="2"
          placeholder="选填"
        />
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Textarea
          v-model:value="editForm.remark"
          :rows="2"
          placeholder="选填"
        />
      </Form.Item>
      <div class="text-xs text-text-tertiary">
        券码、所属会员与模板快照为发放时固化，不可修改；当前失效时间：{{
          formatDateTime(editForm.expireTime)
        }}
      </div>
    </Form>
  </Spin>
</template>
