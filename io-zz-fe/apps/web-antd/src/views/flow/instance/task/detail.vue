<script setup lang="ts">
/**
 * 审批任务详情抽屉内容
 * @description 申请单内容（单据信息 / 审批信息 / 流程图）复用共享组件 InstanceDetail；
 * 待办任务在下方填写审批意见并同意 / 驳回，办理结果由后端推进或终止流程，
 * 成功后由父级关闭抽屉并刷新列表。
 */
import type {
  FormItem,
  InstanceDTO,
  InstanceTaskAction,
  InstanceTaskDTO,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { Button, Form, Input, message, Space, Spin, Tag } from 'ant-design-vue';

import {
  approveInstanceTaskApi,
  getFormDetailApi,
  getInstanceDetailApi,
  getInstanceTaskDetailApi,
  getUserPageApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import FlowForm from '../components/flow-form.vue';
import InstanceDetail from '../components/instance-detail.vue';

const props = defineProps<{
  /** 审批任务ID，undefined 时清空 */
  id?: number;
}>();

const emit = defineEmits<{
  /** 办理成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

const loading = ref(false);
const saving = ref(false);

/** 任务详情（含申请单摘要） */
const detailData = ref<InstanceTaskDTO | null>(null);

/** 申请单详情（审批流水，按 instanceId 单独加载） */
const instanceData = ref<InstanceDTO | null>(null);

/** 审批意见 */
const comment = ref('');

/** 审批人ID → 姓名（批量反查，审批操作区展示用） */
const assigneeNameMap = ref<Map<number, string>>(new Map());

/** 是否待办（展示审批操作） */
const isPending = computed(() => detailData.value?.status === 'PENDING');

/** 办理人节点允许修改的字段权限（仅 EDIT / REQUIRED） */
const editablePermissions = computed(() => {
  const permissions = detailData.value?.formPermissions ?? {};
  return Object.fromEntries(
    Object.entries(permissions).filter(
      ([, permission]) => permission === 'EDIT' || permission === 'REQUIRED',
    ),
  );
});

/** 是否存在可编辑字段（办理人节点） */
const hasEditableFields = computed(
  () => Object.keys(editablePermissions.value).length > 0,
);

/** 表单条目（办理人节点按实例表单加载） */
const formItems = ref<FormItem[]>([]);
const flowFormRef = ref<InstanceType<typeof FlowForm>>();

/** 是否展示可编辑表单（有权限且表单条目加载成功） */
const canEditForm = computed(
  () => hasEditableFields.value && formItems.value.length > 0,
);

/** 加载实例对应表单条目（失败不阻塞审批） */
async function loadFormItems(formId?: null | number) {
  formItems.value = [];
  if (!formId) {
    return;
  }
  try {
    const detail = await getFormDetailApi(formId);
    formItems.value = detail.items ?? [];
  } catch {
    formItems.value = [];
  }
}

/** 当前任务审批人展示 */
function assigneeText(assigneeId?: null | number) {
  if (!assigneeId) {
    return '未指定审批人';
  }
  return assigneeNameMap.value.get(assigneeId) ?? `#${assigneeId}`;
}

/** 批量反查审批人姓名（失败回退展示 ID） */
async function loadAssigneeNames(tasks: InstanceTaskDTO[]) {
  const assigneeIds = [
    ...new Set(
      tasks
        .map((task) => task.assigneeId)
        .filter((id): id is number => typeof id === 'number'),
    ),
  ];
  const missing = assigneeIds.filter((id) => !assigneeNameMap.value.has(id));
  if (missing.length === 0) {
    return;
  }
  try {
    const pageData = await getUserPageApi({ ids: missing, page: 1, pageSize: 100 });
    (pageData.records ?? []).forEach((user) =>
      assigneeNameMap.value.set(user.id, user.nickName || user.username),
    );
  } catch {
    // 名称反查失败回退展示 ID
  }
}

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    instanceData.value = null;
    formItems.value = [];
    comment.value = '';
    try {
      if (id === undefined || !Number.isInteger(id) || id <= 0) {
        return;
      }
      const detail = await getInstanceTaskDetailApi(id);
      detailData.value = detail;
      const instanceId = detail.instance?.id;
      // 申请单详情（审批流水）直接 await：后续展示都依赖它
      const instanceDetail = instanceId ? await getInstanceDetailApi(instanceId) : null;
      instanceData.value = instanceDetail;
      // 办理人节点：按实例表单加载可编辑字段
      if (detail.status === 'PENDING' && hasEditableFields.value) {
        await loadFormItems(instanceDetail?.formId);
      }
      // 审批人姓名反查失败不阻塞主流程
      await loadAssigneeNames([
        ...(detail.assigneeId ? [detail] : []),
        ...(instanceDetail?.tasks ?? []),
      ]);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/**
 * 提交审批（同意 / 驳回）
 * @param action APPROVED 同意 / REJECTED 驳回
 */
async function handleApprove(action: InstanceTaskAction) {
  if (!detailData.value?.id) {
    return;
  }
  if (action === 'REJECTED' && !comment.value.trim()) {
    message.error('驳回请填写审批意见');
    return;
  }
  // 办理人节点：先校验必填字段，再随同意提交修改值
  if (canEditForm.value) {
    const valid = await flowFormRef.value?.validate();
    if (!valid) {
      message.error('请检查表单必填项');
      return;
    }
  }
  saving.value = true;
  try {
    await approveInstanceTaskApi({
      action,
      comment: comment.value.trim() || undefined,
      formData: canEditForm.value
        ? flowFormRef.value?.getEditableValues()
        : undefined,
      id: detailData.value.id,
    });
    message.success(action === 'APPROVED' ? '已同意' : '已驳回');
    emit('success');
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <Spin :spinning="loading">
    <template v-if="detailData">
      <!-- 申请单详情页签：单据信息 / 审批信息 / 流程图 -->
      <InstanceDetail v-if="instanceData" :instance="instanceData" />

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 审批操作（仅待办） -->
      <section v-if="isPending">
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">审批操作</span>
        </div>
        <!-- 办理人节点：按字段权限编辑表单 -->
        <div v-if="canEditForm" class="mb-4">
          <div class="mb-2 text-sm font-medium">表单字段（本节点可修改）</div>
          <FlowForm
            ref="flowFormRef"
            :items="formItems"
            :permissions="detailData.formPermissions"
            :value="instanceData?.formData"
          />
        </div>
        <Form :label-col="{ span: 4 }" :wrapper-col="{ span: 20 }">
          <Form.Item label="审批节点">
            <span class="text-sm">{{ detailData.nodeName || '-' }}</span>
          </Form.Item>
          <Form.Item label="审批人">
            <span class="text-sm">{{ assigneeText(detailData.assigneeId) }}</span>
          </Form.Item>
          <Form.Item label="审批意见">
            <Input.TextArea
              v-model:value="comment"
              :auto-size="{ minRows: 3, maxRows: 6 }"
              allow-clear
              placeholder="请填写审批意见（驳回时必填）"
            />
          </Form.Item>
        </Form>
        <div class="flex justify-end">
          <Space>
            <Button :loading="saving" danger @click="handleApprove('REJECTED')">
              驳回
            </Button>
            <Button :loading="saving" type="primary" @click="handleApprove('APPROVED')">
              同意
            </Button>
          </Space>
        </div>
      </section>

      <!-- 本人办理结果（已办） -->
      <section v-else>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">本人办理结果</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">审批节点</div>
            <div class="mt-1 break-all text-sm">{{ detailData.nodeName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">办理结果</div>
            <div class="mt-1">
              <Tag :color="detailData.action === 'REJECTED' ? 'error' : 'success'">
                {{ detailData.action === 'REJECTED' ? '已驳回' : '已同意' }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">办理时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.dealTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">审批意见</div>
            <div class="mt-1 break-all text-sm">{{ detailData.comment || '-' }}</div>
          </div>
        </div>
      </section>
    </template>
  </Spin>
</template>
