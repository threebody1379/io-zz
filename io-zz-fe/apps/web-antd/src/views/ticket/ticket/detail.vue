<script setup lang="ts">
import type {
  FlowInstanceResult,
  TicketCategoryOption,
  TicketCommunicationDirection,
  TicketCommunicationDTO,
  TicketCommunicationType,
  TicketDTO,
  WebOption,
} from '#/api';

import dayjs from 'dayjs';

import { onMounted, reactive, ref, watch } from 'vue';

import {
  Button,
  DatePicker,
  Empty,
  Form,
  Input,
  InputNumber,
  message,
  Modal,
  Select,
  Space,
  Spin,
  Tag,
} from 'ant-design-vue';

import {
  cancelTicketApprovalApi,
  getTicketCategoryOptions,
  getTicketCommunicationDirectionOptions,
  getTicketCommunicationListApi,
  getTicketCommunicationTypeOptions,
  getTicketDetailApi,
  getTicketFlowProgressApi,
  getTicketFlowStatusOptions,
  getTicketPriorityOptions,
  getTicketStatusOptions,
  submitTicketApprovalApi,
  syncTicketFlowStatusApi,
  upsertTicketCommunicationApi,
} from '#/api';
import { DATE_TIME_FORMAT, DATE_TIME_FORMAT_ISO, formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | TicketDTO>(null);
const loading = ref(false);

const categoryOptions = ref<TicketCategoryOption[]>([]);
const priorityOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const flowStatusOptions = ref<WebOption[]>([]);

/** 关联的流程实例与审批任务流水 */
const flowInstance = ref<null | FlowInstanceResult>(null);
const flowLoading = ref(false);
const submitOpen = ref(false);
const templateId = ref<number>();
const submitting = ref(false);

/** 沟通记录 */
const communications = ref<TicketCommunicationDTO[]>([]);
const commLoading = ref(false);
const commTypeOptions = ref<WebOption[]>([]);
const commDirectionOptions = ref<WebOption[]>([]);
const commFormOpen = ref(false);
const commSaving = ref(false);
const commForm = reactive<{
  id?: number;
  type: TicketCommunicationType;
  direction: TicketCommunicationDirection;
  content: string;
  contact?: string;
  communicateTime?: dayjs.Dayjs;
}>({
  id: undefined,
  type: 'PHONE',
  direction: 'OUT',
  content: '',
  contact: undefined,
  communicateTime: undefined,
});

async function loadCommunications(id: number) {
  commLoading.value = true;
  try {
    communications.value = await getTicketCommunicationListApi({ ticketId: id, limitSize: 200 });
  } catch {
    communications.value = [];
  } finally {
    commLoading.value = false;
  }
}

function openCommCreate() {
  Object.assign(commForm, {
    id: undefined,
    type: 'PHONE' as TicketCommunicationType,
    direction: 'OUT' as TicketCommunicationDirection,
    content: '',
    contact: undefined,
    communicateTime: undefined,
  });
  commFormOpen.value = true;
}

function openCommEdit(row: TicketCommunicationDTO) {
  Object.assign(commForm, {
    id: row.id,
    type: row.type ?? 'PHONE',
    direction: row.direction ?? 'OUT',
    content: row.content ?? '',
    contact: row.contact,
    communicateTime: row.communicateTime ? dayjs(row.communicateTime) : undefined,
  });
  commFormOpen.value = true;
}

async function onCommSave() {
  if (!props.id) return;
  if (!commForm.content?.trim()) {
    message.warning('请填写沟通内容');
    return;
  }
  commSaving.value = true;
  try {
    await upsertTicketCommunicationApi({
      id: commForm.id,
      ticketId: props.id,
      type: commForm.type,
      direction: commForm.direction,
      content: commForm.content,
      contact: commForm.contact,
      communicateTime: commForm.communicateTime?.format(DATE_TIME_FORMAT_ISO),
    });
    message.success('保存成功');
    commFormOpen.value = false;
    await loadCommunications(props.id);
  } finally {
    commSaving.value = false;
  }
}

function commTypeText(code?: string) {
  return commTypeOptions.value.find((item) => item.code === code)?.name ?? code ?? '-';
}

function commDirectionColor(direction?: string) {
  return direction === 'IN' ? 'blue' : 'green';
}

function optText(options: Array<WebOption | TicketCategoryOption>, code?: string | number) {
  return options.find((item) => item.code === code)?.name ?? (code ?? '-');
}

function statusColor(status?: string) {
  if (status === 'RESOLVED') return 'success';
  if (status === 'PROCESSING' || status === 'APPROVING') return 'processing';
  return 'default';
}

function flowStatusColor(status?: string) {
  if (status === 'APPROVED') return 'success';
  if (status === 'RUNNING') return 'processing';
  if (status === 'REJECTED') return 'error';
  return 'default';
}

function flowStatusText(status?: string) {
  return flowStatusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function taskStatusColor(status?: string) {
  if (status === 'DONE') return 'success';
  if (status === 'PENDING') return 'processing';
  return 'default';
}

function slaLevelColor(level?: string) {
  if (level === 'BREACH' || level === 'MISSED') return 'error';
  if (level === 'URGENT') return 'warning';
  if (level === 'WARN') return 'orange';
  if (level === 'MET') return 'success';
  return 'default';
}

async function loadFlow(id: number) {
  flowLoading.value = true;
  try {
    flowInstance.value = await getTicketFlowProgressApi(id);
  } catch {
    flowInstance.value = null;
  } finally {
    flowLoading.value = false;
  }
}

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      flowInstance.value = null;
      communications.value = [];
      return;
    }
    loading.value = true;
    try {
      detailData.value = await getTicketDetailApi(id);
      if (detailData.value?.flowInstanceId) {
        await loadFlow(id);
      } else {
        flowInstance.value = null;
      }
      await loadCommunications(id);
    } catch {
      detailData.value = null;
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

onMounted(() => {
  getTicketCategoryOptions().then((options) => {
    categoryOptions.value = options;
  });
  getTicketPriorityOptions().then((options) => {
    priorityOptions.value = options;
  });
  getTicketStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getTicketFlowStatusOptions().then((options) => {
    flowStatusOptions.value = options;
  });
  getTicketCommunicationTypeOptions().then((options) => {
    commTypeOptions.value = options;
  });
  getTicketCommunicationDirectionOptions().then((options) => {
    commDirectionOptions.value = options;
  });
});

async function onSubmitApproval() {
  const boundByType = !!detailData.value?.typeId;
  if (!props.id || (!boundByType && !templateId.value)) {
    message.warning('请填写流程模板ID');
    return;
  }
  submitting.value = true;
  try {
    const res = await submitTicketApprovalApi(
      props.id,
      boundByType ? {} : { templateId: templateId.value },
    );
    detailData.value = res.ticket;
    flowInstance.value = res.instance;
    submitOpen.value = false;
    templateId.value = undefined;
    message.success('已提交审批');
  } finally {
    submitting.value = false;
  }
}

async function onCancelApproval() {
  if (!props.id) return;
  try {
    const res = await cancelTicketApprovalApi(props.id);
    detailData.value = res.ticket;
    flowInstance.value = null;
    message.success('已撤销审批');
  } catch {
    /* 接口已提示 */
  }
}

async function onSyncFlowStatus() {
  if (!props.id) return;
  try {
    const res = await syncTicketFlowStatusApi(props.id);
    detailData.value = res.ticket;
    await loadFlow(props.id);
    message.success('已同步审批状态');
  } catch {
    /* 接口已提示 */
  }
}
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData" class="mb-4 flex flex-wrap items-center gap-2">
      <Button
        v-if="detailData.status === 'PROCESSING' && !detailData.flowInstanceId"
        size="small"
        type="primary"
        @click="submitOpen = true"
      >
        提交结单审批
      </Button>
      <Button v-if="detailData.flowInstanceId" size="small" @click="onSyncFlowStatus">
        刷新审批状态
      </Button>
      <Button v-if="detailData.flowInstanceId" size="small" danger @click="onCancelApproval">
        撤销审批
      </Button>
    </div>

    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">工单信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">工单编号</div>
          <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">标题</div>
          <div class="mt-1 break-all text-sm">{{ detailData.title || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">工单类型</div>
          <div class="mt-1 break-all text-sm">{{ detailData.typeName || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">业务类型</div>
          <div class="mt-1 break-all text-sm">{{ detailData.bizType || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">业务单号</div>
          <div class="mt-1 break-all text-sm">{{ detailData.bizNo || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">分类</div>
          <div class="mt-1 break-all text-sm">
            {{ optText(categoryOptions, detailData.categoryId) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">优先级</div>
          <div class="mt-1 break-all text-sm">
            {{ optText(priorityOptions, detailData.priority) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">状态</div>
          <div class="mt-1">
            <Tag :color="statusColor(detailData.status)">
              {{ optText(statusOptions, detailData.status) }}
            </Tag>
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">处理人</div>
          <div class="mt-1 break-all text-sm">{{ detailData.assigneePersonName || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">联系人</div>
          <div class="mt-1 break-all text-sm">{{ detailData.contact || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">联系电话</div>
          <div class="mt-1 break-all text-sm">{{ detailData.phone || '-' }}</div>
        </div>
        <div v-if="detailData.flowStatus" class="col-span-2">
          <div class="text-xs text-muted-foreground">审批流</div>
          <div class="mt-1">
            <Tag :color="flowStatusColor(detailData.flowStatus)">
              {{ flowStatusText(detailData.flowStatus) }}
            </Tag>
            <span class="ml-2 text-xs text-muted-foreground">
              流程实例 #{{ detailData.flowInstanceId }}
            </span>
          </div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">内容/描述</div>
          <div class="mt-1 break-all text-sm">{{ detailData.content || '-' }}</div>
        </div>
      </div>
    </section>

    <section v-if="detailData" class="mt-5">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">SLA 服务质量</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">SLA 等级</div>
          <div class="mt-1">
            <Tag v-if="detailData.sla?.level" :color="slaLevelColor(detailData.sla.level)">
              {{ detailData.sla.level }}
            </Tag>
            <span v-else class="text-sm">未配置</span>
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">首次响应截止</div>
          <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.sla?.respondDeadline) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">首次响应</div>
          <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.sla?.respondTime) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">解决截止</div>
          <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.sla?.resolveDeadline) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">解决时间</div>
          <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.sla?.resolveTime) }}</div>
        </div>
      </div>
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">审批流进度</span>
      </div>
      <Spin :spinning="flowLoading">
        <Empty v-if="!flowInstance" description="未关联审批流" />
        <div v-else class="space-y-3">
          <div class="flex items-center gap-2 text-sm">
            <span>流程状态：</span>
            <Tag :color="flowStatusColor(flowInstance.status)">{{ flowStatusText(flowInstance.status) }}</Tag>
            <span class="text-xs text-muted-foreground">
              {{ flowInstance.templateName || flowInstance.templateCode }}
            </span>
          </div>
          <div
            v-for="(task, idx) in flowInstance.tasks || []"
            :key="task.id ?? idx"
            class="rounded border border-border p-3"
          >
            <div class="flex items-center justify-between">
              <span class="text-sm font-medium">{{ task.nodeName || '-' }}</span>
              <Space size="small">
                <Tag :color="taskStatusColor(task.status)">{{ task.status }}</Tag>
                <Tag v-if="task.action" :color="task.action === 'APPROVED' ? 'success' : 'error'">
                  {{ task.action === 'APPROVED' ? '同意' : '驳回' }}
                </Tag>
              </Space>
            </div>
            <div class="mt-1 text-xs text-muted-foreground">
              审批人：{{ task.assigneePersonName || '公共待办' }}
            </div>
            <div v-if="task.comment" class="mt-1 break-all text-sm">意见：{{ task.comment }}</div>
            <div class="mt-1 text-xs text-muted-foreground">
              办理时间：{{ formatDateTime(task.dealTime) }}
            </div>
          </div>
        </div>
      </Spin>
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
      <div class="mb-3 flex items-center justify-between">
        <div class="flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">沟通记录</span>
        </div>
        <Button size="small" type="primary" @click="openCommCreate">新增沟通</Button>
      </div>
      <Spin :spinning="commLoading">
        <Empty v-if="!communications.length" description="暂无沟通记录" />
        <div v-else class="space-y-3">
          <div
            v-for="comm in communications"
            :key="comm.id"
            class="rounded border border-border p-3"
          >
            <div class="flex items-center justify-between">
              <Space size="small">
                <Tag>{{ commTypeText(comm.type) }}</Tag>
                <Tag :color="commDirectionColor(comm.direction)">
                  {{ comm.direction === 'IN' ? '客户发起' : '客服发起' }}
                </Tag>
              </Space>
              <Button size="small" type="link" @click="openCommEdit(comm)">编辑</Button>
            </div>
            <div class="mt-2 break-all text-sm">{{ comm.content || '-' }}</div>
            <div class="mt-1 text-xs text-muted-foreground">
              <span v-if="comm.contact">对象：{{ comm.contact }}　</span>
              <span>沟通时间：{{ formatDateTime(comm.communicateTime ?? comm.createTime) }}　</span>
              <span>录入人：{{ comm.creator || '-' }}</span>
            </div>
          </div>
        </div>
      </Spin>
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">系统信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">创建人</div>
          <div class="mt-1 break-all text-sm">{{ detailData.creator || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">创建时间</div>
          <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.createTime) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">修改人</div>
          <div class="mt-1 break-all text-sm">{{ detailData.modifier || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">修改时间</div>
          <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.modifyTime) }}</div>
        </div>
      </div>
    </section>

    <Modal
      v-model:open="submitOpen"
      title="提交结单审批"
      :confirm-loading="submitting"
      @ok="onSubmitApproval"
    >
      <div class="py-2">
        <div v-if="detailData?.typeId" class="text-sm">
          审批流程由工单类型
          <span class="font-medium">{{ detailData.typeName || `#${detailData.typeId}` }}</span>
          配置，提交后自动解析对应流程模板。
        </div>
        <template v-else>
          <div class="mb-2 text-xs text-muted-foreground">
            工单未关联类型，请填写已发布流程模板的ID。
          </div>
          <InputNumber
            v-model:value="templateId"
            class="w-full"
            :min="1"
            placeholder="流程模板ID"
          />
        </template>
      </div>
    </Modal>

    <Modal
      v-model:open="commFormOpen"
      :confirm-loading="commSaving"
      :title="commForm.id ? '编辑沟通记录' : '新增沟通记录'"
      @ok="onCommSave"
    >
      <Form :model="commForm" :label-col="{ span: 6 }" :wrapper-col="{ span: 17 }">
        <Form.Item label="沟通方式">
          <Select
            v-model:value="commForm.type"
            :options="commTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="沟通方向">
          <Select
            v-model:value="commForm.direction"
            :options="
              commDirectionOptions.map((item) => ({ label: item.name, value: item.code }))
            "
          />
        </Form.Item>
        <Form.Item label="沟通对象">
          <Input v-model:value="commForm.contact" placeholder="对方联系人（可选）" />
        </Form.Item>
        <Form.Item label="沟通时间">
          <DatePicker
            v-model:value="commForm.communicateTime"
            :format="DATE_TIME_FORMAT"
            class="w-full"
            placeholder="留空表示当前时间"
            show-time
          />
        </Form.Item>
        <Form.Item label="沟通内容" required>
          <Input.TextArea v-model:value="commForm.content" :rows="4" placeholder="记录沟通内容" />
        </Form.Item>
      </Form>
    </Modal>
  </Spin>
</template>
