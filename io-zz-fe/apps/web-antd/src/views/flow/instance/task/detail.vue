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
  InstanceTaskSignType,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { useUserStore } from '@vben/stores';

import {
  Button,
  Form,
  Input,
  message,
  Modal,
  Select,
  Space,
  Spin,
  Tag,
} from 'ant-design-vue';

import {
  addSignInstanceTaskApi,
  approveInstanceTaskApi,
  cancelSignInstanceTaskApi,
  delegateInstanceTaskApi,
  getFormDetailApi,
  getInstanceDetailApi,
  getInstanceTaskDetailApi,
  getInstanceTaskSignTypeOptions,
  getPersonPageApi,
  transferInstanceTaskApi,
  undelegateInstanceTaskApi,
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

const userStore = useUserStore();

/** 当前登录用户ID（判断审批操作是否属于本人） */
const currentPersonId = computed(() => Number(userStore.userInfo?.personId ?? 0));

const loading = ref(false);
const saving = ref(false);

/** 任务详情（含申请单摘要） */
const detailData = ref<InstanceTaskDTO | null>(null);

/** 申请单详情（审批流水，按 instanceId 单独加载） */
const instanceData = ref<InstanceDTO | null>(null);

/** 审批意见 */
const comment = ref('');

/** 审批人ID → 姓名（批量反查，审批操作区展示用） */
const assigneePersonNameMap = ref<Map<number, string>>(new Map());

/** 是否待办（展示审批操作） */
const isPending = computed(() => detailData.value?.status === 'PENDING');

/** 是否本人待办：待办且受理人是自己（公共待办未指定受理人，任一用户可办） */
const isMyTask = computed(() => {
  const task = detailData.value;
  if (!isPending.value || !task) {
    return false;
  }
  return !task.assigneePersonId || task.assigneePersonId === currentPersonId.value;
});

/** 是否本人指定了受理人（公共待办需先签收，不能转交 / 委托 / 加签） */
const isOwnPending = computed(
  () => isPending.value && !!detailData.value?.assigneePersonId,
);

/** 是否代办中（ownerPersonId 非空：代办人/委托人均可解除） */
const isDelegated = computed(() => isOwnPending.value && !!detailData.value?.ownerPersonId);

/** 是否委托人本人查看自己委托出去的待办（只能收回，不能审批） */
const isMyDelegated = computed(
  () =>
    isPending.value &&
    !!detailData.value?.ownerPersonId &&
    detailData.value.ownerPersonId === currentPersonId.value,
);

/** 可否审批（同意 / 驳回） */
const canApprove = isMyTask;

/** 可否转交 / 委托 / 加签：代办中的待办由委托人负责，代办人不宜再改派 */
const canTransfer = computed(() => isMyTask.value && isOwnPending.value && !isDelegated.value);
const canDelegate = computed(() => isMyTask.value && isOwnPending.value && !isDelegated.value);
const canAddSign = computed(() => isMyTask.value && isOwnPending.value && !isDelegated.value);
/** 可否解除委托：委托人可收回、代办人可退回 */
const canUndelegate = computed(() => isMyDelegated.value || (isMyTask.value && isDelegated.value));

/** 是否展示审批操作区（本人待办，或委托人查看委托出去的待办） */
const showOperationPanel = computed(
  () => isPending.value && (canApprove.value || canUndelegate.value),
);

/** 已办结果文案 */
const actionText = computed(() => {
  switch (detailData.value?.action) {
    case 'APPROVED': {
      return '已同意';
    }
    case 'REJECTED': {
      return '已驳回';
    }
    default: {
      return '-';
    }
  }
});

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
function assigneeText(assigneePersonId?: null | number) {
  if (!assigneePersonId) {
    return '未指定审批人';
  }
  return assigneePersonNameMap.value.get(assigneePersonId) ?? `#${assigneePersonId}`;
}

/** 批量反查审批人姓名（失败回退展示 ID） */
async function loadAssigneePersonNames(tasks: InstanceTaskDTO[]) {
  const assigneePersonIds = [
    ...new Set(
      tasks
        .map((task) => task.assigneePersonId)
        .filter((id): id is number => typeof id === 'number'),
    ),
  ];
  const missing = assigneePersonIds.filter((id) => !assigneePersonNameMap.value.has(id));
  if (missing.length === 0) {
    return;
  }
  try {
    const pageData = await getPersonPageApi({ ids: missing, page: 1, pageSize: 100 });
    (pageData.records ?? []).forEach((user) =>
      assigneePersonNameMap.value.set(user.id, user.name),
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
      await loadAssigneePersonNames([
        ...(detail.assigneePersonId ? [detail] : []),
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

/* ------------------------------ 转交待办 ------------------------------ */

/** 转交弹窗开关 */
const transferOpen = ref(false);
const transferSaving = ref(false);
/** 目标受理人 */
const transferTargetId = ref<number>();
/** 转交原因 */
const transferComment = ref('');
/** 人员候选项（远程搜索） */
const userOptions = ref<{ label: string; value: number }[]>([]);
const userSearching = ref(false);

/** 远程搜索转交候选人（keyword 匹配姓名 / 人员编码） */
async function searchUsers(keyword: string) {
  userSearching.value = true;
  try {
    const pageData = await getPersonPageApi({
      ...(keyword ? { keyword } : {}),
      page: 1,
      pageSize: 20,
    });
    userOptions.value = (pageData.records ?? []).map((user) => ({
      label: user.name,
      value: user.id,
    }));
  } finally {
    userSearching.value = false;
  }
}

/** 打开转交弹窗（默认拉取一页候选人员） */
function openTransfer() {
  transferTargetId.value = undefined;
  transferComment.value = '';
  transferOpen.value = true;
  if (userOptions.value.length === 0) {
    void searchUsers('');
  }
}

/** 提交转交：成功后由父级刷新列表（原受理人不再看到该待办） */
async function handleTransfer() {
  if (!detailData.value?.id) {
    return;
  }
  if (!transferTargetId.value) {
    message.error('请选择转交人');
    return;
  }
  transferSaving.value = true;
  try {
    await transferInstanceTaskApi({
      id: detailData.value.id,
      targetPersonId: transferTargetId.value,
      comment: transferComment.value.trim() || undefined,
    });
    message.success('已转交');
    transferOpen.value = false;
    emit('success');
  } finally {
    transferSaving.value = false;
  }
}

/* ------------------------------ 委托（代办） ------------------------------ */

/** 委托弹窗开关 */
const delegateOpen = ref(false);
const delegateSaving = ref(false);
/** 代办人 */
const delegateTargetId = ref<number>();
/** 委托说明 */
const delegateComment = ref('');

/** 打开委托弹窗（默认拉取一页候选人员） */
function openDelegate() {
  delegateTargetId.value = undefined;
  delegateComment.value = '';
  delegateOpen.value = true;
  if (userOptions.value.length === 0) {
    void searchUsers('');
  }
}

/** 提交委托：代办人办结即可，委托人仍可按委托人维度追溯 */
async function handleDelegate() {
  if (!detailData.value?.id) {
    return;
  }
  if (!delegateTargetId.value) {
    message.error('请选择代办人');
    return;
  }
  delegateSaving.value = true;
  try {
    await delegateInstanceTaskApi({
      id: detailData.value.id,
      targetPersonId: delegateTargetId.value,
      comment: delegateComment.value.trim() || undefined,
    });
    message.success('已委托');
    delegateOpen.value = false;
    emit('success');
  } finally {
    delegateSaving.value = false;
  }
}

/* ------------------------------ 解除委托 ------------------------------ */

/** 解除委托弹窗开关（代办人退回 / 委托人收回） */
const undelegateOpen = ref(false);
const undelegateSaving = ref(false);
const undelegateComment = ref('');

function openUndelegate() {
  undelegateComment.value = '';
  undelegateOpen.value = true;
}

/** 提交解除委托：待办回到委托人 */
async function handleUndelegate() {
  if (!detailData.value?.id) {
    return;
  }
  undelegateSaving.value = true;
  try {
    await undelegateInstanceTaskApi({
      id: detailData.value.id,
      comment: undelegateComment.value.trim() || undefined,
    });
    message.success('已解除委托');
    undelegateOpen.value = false;
    emit('success');
  } finally {
    undelegateSaving.value = false;
  }
}

/* ------------------------------ 加签 ------------------------------ */

/** 加签弹窗开关 */
const addSignOpen = ref(false);
const addSignSaving = ref(false);
/** 加签人（可多人） */
const addSignUserIds = ref<number[]>([]);
/** 加签类型：前 / 后 / 并行 */
const addSignType = ref<InstanceTaskSignType>('PARALLEL');
/** 加签说明 */
const addSignComment = ref('');
/** 加签类型选项 */
const signTypeOptions = ref<{ label: string; value: string }[]>([]);

/** 加签说明标签：按类型提示先后顺序 */
const addSignCommentLabel = computed(() => {
  switch (addSignType.value) {
    case 'AFTER': {
      return '加签说明（您先审批，通过后再由加签人审批）';
    }
    case 'BEFORE': {
      return '加签说明（加签人先审批，通过后再回到您）';
    }
    default: {
      return '加签说明（与您同时审批）';
    }
  }
});

/** 加载加签类型字典（失败回退内置三项） */
async function loadSignTypeOptions() {
  const options = await getInstanceTaskSignTypeOptions();
  signTypeOptions.value = options.map((option) => ({
    label: option.name,
    value: option.code,
  }));
}

function openAddSign() {
  addSignUserIds.value = [];
  addSignType.value = 'PARALLEL';
  addSignComment.value = '';
  addSignOpen.value = true;
  if (signTypeOptions.value.length === 0) {
    void loadSignTypeOptions();
  }
  if (userOptions.value.length === 0) {
    void searchUsers('');
  }
}

/** 提交加签：节点改为全员同意，按类型排出先后 */
async function handleAddSign() {
  if (!detailData.value?.id) {
    return;
  }
  if (addSignUserIds.value.length === 0) {
    message.error('请选择加签人');
    return;
  }
  addSignSaving.value = true;
  try {
    await addSignInstanceTaskApi({
      id: detailData.value.id,
      personIds: addSignUserIds.value,
      type: addSignType.value,
      comment: addSignComment.value.trim() || undefined,
    });
    message.success('已加签');
    addSignOpen.value = false;
    emit('success');
  } finally {
    addSignSaving.value = false;
  }
}

/* ------------------------------ 撤回加签 ------------------------------ */

/**
 * 本人可撤回的加签待办：同一引擎任务下未办理，且由本人发起（或本人就是加签人）
 */
const cancellableSigns = computed<InstanceTaskDTO[]>(() => {
  const task = detailData.value;
  if (!task?.flowableTaskId) {
    return [];
  }
  return (instanceData.value?.tasks ?? []).filter(
    (record) =>
      record.signType &&
      record.status === 'PENDING' &&
      record.flowableTaskId === task.flowableTaskId &&
      (record.signFromPersonId === currentPersonId.value ||
        record.assigneePersonId === currentPersonId.value),
  );
});

/** 是否展示「撤回加签」按钮 */
const canCancelSign = computed(
  () => isPending.value && cancellableSigns.value.length > 0,
);

const cancelSignOpen = ref(false);
const cancelSignSaving = ref(false);
const cancelSignComment = ref('');

function openCancelSign() {
  cancelSignComment.value = '';
  cancelSignOpen.value = true;
}

/** 提交撤回加签：仅撤未办理的加签待办，撤回后节点按剩余审批人统计 */
async function handleCancelSign() {
  if (!detailData.value?.id) {
    return;
  }
  cancelSignSaving.value = true;
  try {
    const result = await cancelSignInstanceTaskApi({
      id: detailData.value.id,
      comment: cancelSignComment.value.trim() || undefined,
    });
    message.success(
      result.hasAddedSign ? '已撤回部分加签' : '已撤回加签，恢复原审批口径',
    );
    cancelSignOpen.value = false;
    emit('success');
  } finally {
    cancelSignSaving.value = false;
  }
}
</script>

<template>
  <Spin :spinning="loading">
    <template v-if="detailData">
      <!-- 申请单详情页签：单据信息 / 审批信息 / 流程图 -->
      <InstanceDetail v-if="instanceData" :instance="instanceData" />

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 审批操作（本人待办；委托人查看自己委托出去的待办时只可解除委托） -->
      <section v-if="showOperationPanel">
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">审批操作</span>
        </div>
        <!-- 办理人节点：按字段权限编辑表单 -->
        <div v-if="canApprove && canEditForm" class="mb-4">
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
            <span class="text-sm">{{ assigneeText(detailData.assigneePersonId) }}</span>
          </Form.Item>
          <Form.Item v-if="detailData.ownerPersonId" label="委托来源">
            <span class="text-sm">
              {{ detailData.ownerPersonName || assigneeText(detailData.ownerPersonId) }} 委托代办
            </span>
          </Form.Item>
          <Form.Item v-if="canApprove" label="审批意见">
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
            <Button v-if="canTransfer" :loading="saving" @click="openTransfer">
              转交
            </Button>
            <Button v-if="canDelegate" :loading="saving" @click="openDelegate">
              委托
            </Button>
            <Button v-if="canAddSign" :loading="saving" @click="openAddSign">
              加签
            </Button>
            <Button
              v-if="canCancelSign"
              :loading="saving"
              @click="openCancelSign"
            >
              撤回加签
            </Button>
            <Button
              v-if="canUndelegate"
              :loading="saving"
              @click="openUndelegate"
            >
              解除委托
            </Button>
            <Button
              v-if="canApprove"
              :loading="saving"
              danger
              @click="handleApprove('REJECTED')"
            >
              驳回
            </Button>
            <Button
              v-if="canApprove"
              :loading="saving"
              type="primary"
              @click="handleApprove('APPROVED')"
            >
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
                {{ actionText }}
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

  <!-- 转交待办：转出人不再看到该待办，目标人收到新的待办 -->
  <Modal
    v-model:open="transferOpen"
    :confirm-loading="transferSaving"
    title="转交待办"
    @ok="handleTransfer"
  >
    <Form layout="vertical">
      <Form.Item label="转交给" required>
        <Select
          v-model:value="transferTargetId"
          :filter-option="false"
          :loading="userSearching"
          :options="userOptions"
          placeholder="输入姓名搜索"
          show-search
          @search="searchUsers"
        />
      </Form.Item>
      <Form.Item label="转交原因">
        <Input.TextArea
          v-model:value="transferComment"
          :auto-size="{ maxRows: 4, minRows: 2 }"
          allow-clear
          placeholder="选填"
        />
      </Form.Item>
    </Form>
  </Modal>

  <!-- 委托（代办）：代办人办结即可，委托人随时可收回 -->
  <Modal
    v-model:open="delegateOpen"
    :confirm-loading="delegateSaving"
    title="委托（代办）"
    @ok="handleDelegate"
  >
    <Form layout="vertical">
      <Form.Item label="代办人" required>
        <Select
          v-model:value="delegateTargetId"
          :filter-option="false"
          :loading="userSearching"
          :options="userOptions"
          placeholder="输入姓名搜索"
          show-search
          @search="searchUsers"
        />
      </Form.Item>
      <Form.Item label="委托说明">
        <Input.TextArea
          v-model:value="delegateComment"
          :auto-size="{ maxRows: 4, minRows: 2 }"
          allow-clear
          placeholder="选填，如：出差期间请代为审批"
        />
      </Form.Item>
    </Form>
  </Modal>

  <!-- 撤回加签：仅撤未办理的加签待办，撤回后节点按剩余审批人统计 -->
  <Modal
    v-model:open="cancelSignOpen"
    :confirm-loading="cancelSignSaving"
    title="撤回加签"
    @ok="handleCancelSign"
  >
    <Form layout="vertical">
      <Form.Item label="将撤回的加签人">
        <span class="text-sm">
          {{
            cancellableSigns
              .map((item) => item.assigneePersonName || assigneeText(item.assigneePersonId))
              .join('、')
          }}
        </span>
      </Form.Item>
      <Form.Item label="撤回原因">
        <Input.TextArea
          v-model:value="cancelSignComment"
          :auto-size="{ maxRows: 4, minRows: 2 }"
          allow-clear
          placeholder="选填"
        />
      </Form.Item>
    </Form>
  </Modal>

  <!-- 解除委托：代办人退回 / 委托人收回，待办回到委托人 -->
  <Modal
    v-model:open="undelegateOpen"
    :confirm-loading="undelegateSaving"
    title="解除委托"
    @ok="handleUndelegate"
  >
    <Form layout="vertical">
      <Form.Item label="解除原因">
        <Input.TextArea
          v-model:value="undelegateComment"
          :auto-size="{ maxRows: 4, minRows: 2 }"
          allow-clear
          placeholder="选填"
        />
      </Form.Item>
    </Form>
  </Modal>

  <!-- 加签：追加必审人，节点改为全员同意，按类型排出先后 -->
  <Modal
    v-model:open="addSignOpen"
    :confirm-loading="addSignSaving"
    title="加签"
    @ok="handleAddSign"
  >
    <Form layout="vertical">
      <Form.Item label="加签人" required>
        <Select
          v-model:value="addSignUserIds"
          :filter-option="false"
          :loading="userSearching"
          :options="userOptions"
          mode="multiple"
          placeholder="输入姓名搜索，可选择多人"
          show-search
          @search="searchUsers"
        />
      </Form.Item>
      <Form.Item label="加签方式">
        <Select v-model:value="addSignType" :options="signTypeOptions" />
      </Form.Item>
      <Form.Item :label="addSignCommentLabel">
        <Input.TextArea
          v-model:value="addSignComment"
          :auto-size="{ maxRows: 3, minRows: 2 }"
          allow-clear
          placeholder="选填"
        />
      </Form.Item>
    </Form>
  </Modal>
</template>
