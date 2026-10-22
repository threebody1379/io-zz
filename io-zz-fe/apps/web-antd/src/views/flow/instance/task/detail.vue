<script setup lang="ts">
/**
 * 审批任务详情抽屉内容
 * @description 展示申请信息、表单内容（只读）与审批流水，待办任务可填写审批意见并
 * 同意 / 驳回；办理结果由后端推进或终止流程，成功后由父级关闭抽屉并刷新列表。
 */
import type {
  FormItem,
  InstanceDTO,
  InstanceTaskAction,
  InstanceTaskDTO,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { Button, Form, Input, message, Space, Spin, Timeline } from 'ant-design-vue';

import {
  approveInstanceTaskApi,
  getFormDetailApi,
  getInstanceDetailApi,
  getInstanceTaskDetailApi,
  getUserPageApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import FlowForm from '../components/flow-form.vue';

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

/** 表单条目（按申请单 formId 加载，用于只读渲染表单内容） */
const formItems = ref<FormItem[]>([]);

/** 审批意见 */
const comment = ref('');

/** 审批人ID → 姓名（批量反查） */
const assigneeNameMap = ref<Map<number, string>>(new Map());

/** 是否待办（展示审批操作） */
const isPending = computed(() => detailData.value?.status === 'PENDING');

/** 审批人展示 */
function assigneeText(assigneeId?: null | number) {
  if (!assigneeId) {
    return '未指定审批人';
  }
  return assigneeNameMap.value.get(assigneeId) ?? `#${assigneeId}`;
}

/** 任务状态 → 文本 */
function taskStatusText(task: InstanceTaskDTO) {
  if (task.status === 'DONE') {
    return task.action === 'REJECTED' ? '已驳回' : '已同意';
  }
  if (task.status === 'CANCELLED') {
    return '已取消';
  }
  return '待审批';
}

/** 任务状态 → 时间线颜色 */
function taskColor(task: InstanceTaskDTO) {
  if (task.status === 'DONE') {
    return task.action === 'REJECTED' ? 'red' : 'green';
  }
  if (task.status === 'CANCELLED') {
    return 'gray';
  }
  return 'blue';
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

/** 加载表单条目 */
async function loadFormItems(formId?: null | number) {
  formItems.value = [];
  if (!formId) {
    return;
  }
  try {
    const detail = await getFormDetailApi(formId);
    formItems.value = detail.items ?? [];
  } catch {
    // 表单加载失败时表单内容区显示空态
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
      // 申请单详情（审批流水）直接 await：后续展示与姓名反查都依赖它
      const instanceDetail = instanceId ? await getInstanceDetailApi(instanceId) : null;
      instanceData.value = instanceDetail;
      // 表单条目与审批人姓名反查并行，失败不阻塞主流程
      await Promise.all([
        loadFormItems(detail.instance?.formId),
        loadAssigneeNames([
          ...(detail.assigneeId ? [detail] : []),
          ...(instanceDetail?.tasks ?? []),
        ]),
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
  saving.value = true;
  try {
    await approveInstanceTaskApi({
      action,
      comment: comment.value.trim() || undefined,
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
      <!-- 申请信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">申请信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">申请单号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.instance?.code || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">申请标题</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.instance?.title || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属流程</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.instance?.templateName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发起人</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.instance?.applicantName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发起时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.instance?.startTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">当前节点</div>
            <div class="mt-1 break-all text-sm">{{ detailData.nodeName || '-' }}</div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 表单内容 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">表单内容</span>
        </div>
        <FlowForm
          :items="formItems"
          readonly
          :value="detailData.instance?.formData"
        />
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 审批操作（仅待办） -->
      <section v-if="isPending">
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">审批意见</span>
        </div>
        <Form :label-col="{ span: 4 }" :wrapper-col="{ span: 20 }">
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
        <div class="flex justify-end gap-2">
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

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 审批流水 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">审批流水</span>
        </div>
        <Timeline v-if="(instanceData?.tasks ?? []).length > 0">
          <Timeline.Item
            v-for="task in instanceData?.tasks"
            :key="task.id"
            :color="taskColor(task)"
          >
            <div class="text-sm font-medium">{{ task.nodeName }}</div>
            <div class="mt-1 text-xs text-muted-foreground">
              {{ assigneeText(task.assigneeId) }} · {{ taskStatusText(task) }}
              <span v-if="task.dealTime"> · {{ formatDateTime(task.dealTime) }}</span>
            </div>
            <div v-if="task.comment" class="mt-1 break-all text-sm">
              审批意见：{{ task.comment }}
            </div>
          </Timeline.Item>
        </Timeline>
        <div v-else class="text-sm text-muted-foreground">暂无审批记录</div>
      </section>
    </template>
  </Spin>
</template>
