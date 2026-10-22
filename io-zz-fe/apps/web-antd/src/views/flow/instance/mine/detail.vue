<script setup lang="ts">
/**
 * 申请单详情抽屉内容
 * @description 展示申请信息、表单内容（只读）与审批流水（Timeline）；
 * 审批人姓名按 assigneeId 批量反查（uc 用户接口），查不到回退 ID。
 */
import type {
  FormItem,
  InstanceDTO,
  InstanceStatus,
  InstanceTaskDTO,
} from '#/api';

import { ref, watch } from 'vue';

import { Spin, Tag, Timeline } from 'ant-design-vue';

import {
  getFormDetailApi,
  getInstanceDetailApi,
  getInstanceStatusOptions,
  getUserPageApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import FlowForm from '../components/flow-form.vue';

const props = defineProps<{
  /** 申请单 ID，undefined 时清空 */
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<InstanceDTO | null>(null);

/** 状态下拉选项（标签文本） */
const statusOptions = ref<{ code: string; name: string }[]>([]);

/** 审批人ID → 姓名（批量反查） */
const assigneeNameMap = ref<Map<number, string>>(new Map());

/** 表单条目（按申请单 formId 加载，用于只读渲染表单内容） */
const formItems = ref<FormItem[]>([]);

/** 状态 → 标签色 */
function statusColor(status?: InstanceStatus) {
  if (status === 'APPROVED') {
    return 'success';
  }
  if (status === 'REJECTED') {
    return 'error';
  }
  if (status === 'CANCELLED') {
    return 'default';
  }
  return 'processing';
}

/** 状态 → 文本 */
function statusText(status?: InstanceStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-'
  );
}

/** 审批人展示：姓名（查不到回退 ID；公共待办显示“未指定”） */
function assigneeText(task: InstanceTaskDTO) {
  if (!task.assigneeId) {
    return '未指定审批人';
  }
  return assigneeNameMap.value.get(task.assigneeId) ?? `#${task.assigneeId}`;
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

/** 批量反查审批人姓名（失败不阻塞详情展示） */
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

/** 加载表单条目（申请单未关联表单时为空） */
async function loadFormItems(formId?: null | number) {
  formItems.value = [];
  if (!formId) {
    return;
  }
  try {
    const detail = await getFormDetailApi(formId);
    formItems.value = detail.items ?? [];
  } catch {
    // 表单加载失败时表单内容区显示空态，不阻塞其它信息展示
  }
}

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    formItems.value = [];
    try {
      if (id === undefined || !Number.isInteger(id) || id <= 0) {
        return;
      }
      const detail = await getInstanceDetailApi(id);
      detailData.value = detail;
      await Promise.all([
        loadAssigneeNames(detail.tasks ?? []),
        loadFormItems(detail.formId),
      ]);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getInstanceStatusOptions().then((options) => {
  statusOptions.value = options;
});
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
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">申请标题</div>
            <div class="mt-1 break-all text-sm">{{ detailData.title || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属流程</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.templateName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发起人</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.applicantName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属机构</div>
            <div class="mt-1 break-all text-sm">{{ detailData.orgName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发起时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.startTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">结束时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.endTime) }}
            </div>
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
        <FlowForm :items="formItems" readonly :value="detailData.formData" />
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 审批流水 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">审批流水</span>
        </div>
        <Timeline v-if="(detailData.tasks ?? []).length > 0">
          <Timeline.Item v-for="task in detailData.tasks" :key="task.id" :color="taskColor(task)">
            <div class="text-sm font-medium">{{ task.nodeName }}</div>
            <div class="mt-1 text-xs text-muted-foreground">
              {{ assigneeText(task) }} · {{ taskStatusText(task) }}
              <span v-if="task.dealTime">
                · {{ formatDateTime(task.dealTime) }}
              </span>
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
