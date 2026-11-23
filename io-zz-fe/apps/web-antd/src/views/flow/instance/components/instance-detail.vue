<script setup lang="ts">
/**
 * 流程实例详情内容（页签：单据信息 / 审批信息 / 流程图）
 * @description 由「我的申请」与「待办审批」详情抽屉共用：
 * - 单据信息：申请单基本信息 + 关联表单动态渲染（只读，按 formId 加载表单条目）；
 * - 审批信息：审批发起人信息 + 审批节点办理记录（节点/审批人/结果/时间/意见）；
 * - 流程图：按模板 bpmnXml 还原节点串模型只读渲染（切到该页签时才加载模板详情）。
 */
import type { TableColumnsType } from 'ant-design-vue';

import type {
  FormItem,
  InstanceDTO,
  InstanceStatus,
  InstanceTaskDTO,
  TemplateDTO,
  WebOption,
} from '#/api';
import type {
  SimpleFlowModel,
  SimpleFlowNode,
} from '#/views/flow/template/template/design/simple/model';

import { computed, ref, watch } from 'vue';

import { Alert, Collapse, Empty, Spin, Table, Tabs, Tag } from 'ant-design-vue';

import {
  getFormDetailApi,
  getInstanceStatusOptions,
  getTemplateDetailApi,
  getPersonPageApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';
import { parseSimpleModel } from '#/views/flow/template/template/design/simple/compiler';

import FlowDiagram from './flow-diagram.vue';
import FlowForm from './flow-form.vue';

const props = defineProps<{
  /** 申请单数据（父级加载后传入） */
  instance?: InstanceDTO | null;
}>();

/** 当前页签 */
const activeTab = ref('form');

/** 表单条目加载中 */
const formLoading = ref(false);

/** 表单条目（申请单未关联表单时为空） */
const formItems = ref<FormItem[]>([]);

/** 状态下拉选项（标签文本） */
const statusOptions = ref<WebOption[]>([]);

/** 审批人ID → 姓名（批量反查） */
const assigneePersonNameMap = ref<Map<number, string>>(new Map());

/** 模板详情（流程图页签懒加载） */
const templateDetail = ref<null | TemplateDTO>(null);
/** 模板详情加载中 */
const templateLoading = ref(false);
/** 模板详情是否已加载过（避免重复请求） */
const templateLoaded = ref(false);

/** 节点串模型（bpmnXml 还原；旧版 BPMN 无法还原时为 null） */
const simpleModel = computed<null | SimpleFlowModel>(() =>
  parseSimpleModel(templateDetail.value?.bpmnXml),
);

/** 抄送人ID → 姓名（流程图页签展示姓名，不展示 ID） */
const ccNameMap = ref<Map<string, string>>(new Map());

/** 审批中的任务（当前节点） */
const pendingTask = computed<InstanceTaskDTO | undefined>(() =>
  (props.instance?.tasks ?? []).find((task) => task.status === 'PENDING'),
);

/** 审批节点列定义 */
const taskColumns: TableColumnsType = [
  { dataIndex: 'nodeName', key: 'nodeName', title: '审批节点', width: 140 },
  { dataIndex: 'assignee', key: 'assignee', title: '审批人', width: 120 },
  { dataIndex: 'result', key: 'result', title: '办理结果', width: 100 },
  { dataIndex: 'dealTime', key: 'dealTime', title: '办理时间', width: 170 },
  {
    dataIndex: 'comment',
    key: 'comment',
    title: '审批意见',
    width: 200,
    ellipsis: true,
  },
];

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

/** 审批人展示：姓名（办理回填）→ 反查姓名 → 公共待办兜底 */
function assigneeText(task: InstanceTaskDTO) {
  if (task.assigneePersonName) {
    return task.assigneePersonName;
  }
  if (!task.assigneePersonId) {
    return '公共待办';
  }
  return assigneePersonNameMap.value.get(task.assigneePersonId) ?? `#${task.assigneePersonId}`;
}

/** 办理结果 → 标签 */
function resultTag(task: InstanceTaskDTO) {
  if (task.status === 'DONE') {
    return task.action === 'REJECTED'
      ? { color: 'error', text: '已驳回' }
      : { color: 'success', text: '已同意' };
  }
  if (task.status === 'CANCELLED') {
    return { color: 'default', text: '已取消' };
  }
  return { color: 'processing', text: '待审批' };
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

/** 收集模型中的抄送人ID（含分支递归），仅保留合法数字ID */
function collectCcPersonIds(nodes: SimpleFlowNode[]): number[] {
  const ids = new Set<number>();
  const walk = (list: SimpleFlowNode[]) => {
    list.forEach((node) => {
      if (node.type === 'cc') {
        (node.ccUsers ?? '').split(',').forEach((part) => {
          const id = Number(part.trim());
          if (Number.isInteger(id) && id > 0) {
            ids.add(id);
          }
        });
      }
      node.branches?.forEach((branch) => walk(branch.nodes));
    });
  };
  walk(nodes);
  return [...ids];
}

/** 批量反查抄送人姓名（失败回退展示 ID） */
async function loadCcNames(model: SimpleFlowModel) {
  const missing = collectCcPersonIds(model.nodes ?? []).filter(
    (id) => !ccNameMap.value.has(String(id)),
  );
  if (missing.length === 0) {
    return;
  }
  try {
    const pageData = await getPersonPageApi({
      ids: missing,
      page: 1,
      pageSize: 100,
    });
    const names = new Map(ccNameMap.value);
    (pageData.records ?? []).forEach((user) =>
      names.set(String(user.id), user.name),
    );
    ccNameMap.value = names;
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
  formLoading.value = true;
  try {
    const detail = await getFormDetailApi(formId);
    formItems.value = detail.items ?? [];
  } catch {
    // 表单加载失败时表单内容区显示空态，不阻塞其它信息展示
  } finally {
    formLoading.value = false;
  }
}

/** 加载模板详情（流程图页签首次激活时懒加载） */
async function loadTemplateDetail(templateId?: number) {
  if (templateLoaded.value || !templateId) {
    return;
  }
  templateLoaded.value = true;
  templateLoading.value = true;
  try {
    templateDetail.value = await getTemplateDetailApi(templateId);
  } catch {
    // 错误提示由请求层统一处理；失败时按空态提示
  } finally {
    templateLoading.value = false;
  }
}

/** 申请单切换：重置附属数据并重新加载表单与审批人姓名 */
watch(
  () => props.instance,
  async (instance) => {
    formItems.value = [];
    templateDetail.value = null;
    templateLoaded.value = false;
    activeTab.value = 'form';
    if (!instance) {
      return;
    }
    await Promise.all([
      loadFormItems(instance.formId),
      loadAssigneePersonNames(instance.tasks ?? []),
    ]);
  },
  { immediate: true },
);

/** 切到流程图页签时懒加载模板详情 */
watch(activeTab, (key) => {
  if (key === 'diagram') {
    loadTemplateDetail(props.instance?.templateId);
  }
});

/** 模型还原后反查抄送人姓名（流程图展示姓名而非 ID） */
watch(
  simpleModel,
  (model) => {
    if (model) {
      loadCcNames(model);
    }
  },
  { immediate: true },
);

getInstanceStatusOptions().then((options) => {
  statusOptions.value = options;
});
</script>

<template>
  <Tabs v-if="instance" v-model:active-key="activeTab">
    <!-- 单据信息：申请单基本信息 + 关联表单动态展示 -->
    <Tabs.TabPane key="form" tab="单据信息">
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">单据信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">申请单号</div>
            <div class="mt-1 break-all text-sm">{{ instance.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">申请标题</div>
            <div class="mt-1 break-all text-sm">{{ instance.title || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属流程</div>
            <div class="mt-1 break-all text-sm">
              {{ instance.templateName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发起人</div>
            <div class="mt-1 break-all text-sm">
              {{ instance.applicantPersonName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属机构</div>
            <div class="mt-1 break-all text-sm">{{ instance.orgName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(instance.status)">
                {{ statusText(instance.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发起时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(instance.startTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">结束时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(instance.endTime) }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 表单内容：按关联表单设计器产物动态渲染（只读） -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">表单内容</span>
        </div>
        <Spin :spinning="formLoading">
          <FlowForm :items="formItems" readonly :value="instance.formData" />
        </Spin>
      </section>
    </Tabs.TabPane>

    <!-- 审批信息：审批发起人 + 审批节点办理记录 -->
    <Tabs.TabPane key="approval" tab="审批信息">
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">审批发起人</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4 md:grid-cols-4">
          <div>
            <div class="text-xs text-muted-foreground">发起人</div>
            <div class="mt-1 break-all text-sm">
              {{ instance.applicantPersonName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属机构</div>
            <div class="mt-1 break-all text-sm">{{ instance.orgName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发起时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(instance.startTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">当前节点</div>
            <div class="mt-1 break-all text-sm">
              {{ pendingTask?.nodeName || '-' }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 审批节点：办理记录表 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">审批节点</span>
        </div>
        <Table
          :columns="taskColumns"
          :data-source="instance.tasks ?? []"
          :pagination="false"
          :scroll="{ x: 730 }"
          row-key="id"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'assignee'">
              {{ assigneeText(record as InstanceTaskDTO) }}
            </template>
            <template v-if="column.key === 'result'">
              <Tag :color="resultTag(record as InstanceTaskDTO).color">
                {{ resultTag(record as InstanceTaskDTO).text }}
              </Tag>
            </template>
            <template v-if="column.key === 'dealTime'">
              {{ formatDateTime((record as InstanceTaskDTO).dealTime) }}
            </template>
            <template v-if="column.key === 'comment'">
              {{ (record as InstanceTaskDTO).comment || '-' }}
            </template>
          </template>
        </Table>
        <div
          v-if="(instance.tasks ?? []).length === 0"
          class="text-sm text-muted-foreground"
        >
          暂无审批记录
        </div>
      </section>
    </Tabs.TabPane>

    <!-- 流程图：模板 bpmnXml 还原节点串（旧版 BPMN 无法还原时展示原文） -->
    <Tabs.TabPane key="diagram" tab="流程图">
      <div
        v-if="templateLoading"
        class="py-10 text-center text-sm text-muted-foreground"
      >
        流程图加载中…
      </div>
      <template v-else>
        <FlowDiagram
          v-if="simpleModel"
          :model="simpleModel"
          :names="ccNameMap"
        />
        <template v-else-if="templateDetail?.bpmnXml">
          <Alert
            show-icon
            type="warning"
            message="该流程为旧版 BPMN 设计，无法图形化展示"
            description="可展开下方 BPMN XML 查看流程定义原文。"
          />
          <Collapse class="mt-3">
            <Collapse.Panel key="xml" title="查看 BPMN XML">
              <pre
                class="max-h-80 overflow-auto whitespace-pre-wrap break-all text-xs"
              >{{ templateDetail.bpmnXml }}</pre>
            </Collapse.Panel>
          </Collapse>
        </template>
        <Empty v-else description="流程尚未发布，暂无流程图" />
      </template>
    </Tabs.TabPane>
  </Tabs>
</template>
