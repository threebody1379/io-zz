<script setup lang="ts">
import type { MdmOrgTreeNode, TemplateDTO, TemplateUpsertParams } from '#/api';

import type { SimpleFlowModel, SimpleFlowNode } from './simple/model';
import type { OrgNameMap, WflowNode } from './wflow/model-adapter';

import { computed, ref, watch } from 'vue';

import { Alert, Button, message, Popconfirm, Spin, Tooltip } from 'ant-design-vue';

import { IconifyIcon } from '@vben/icons';

import {
  deployTemplateApi,
  formItemToRule,
  getFormDetailApi,
  getMdmOrgTreeApi,
  getRoleListApi,
  getTemplateDetailApi,
  getPersonListApi,
  getWorkGroupListApi,
  upsertTemplateApi,
} from '#/api';

import { compileSimpleModel, parseSimpleModel } from './simple/compiler';
import { createEmptyModel } from './simple/model';
import { setFormRules } from './wflow/form-interface';
import { simpleToWflow, wflowToSimple } from './wflow/model-adapter';
import ProcessDesigner from './wflow/ProcessDesigner.vue';

/**
 * 流程设计器（简易节点串）
 * @description
 * - 设计态：wflow 钉钉/飞书式节点串（element-plus），编辑 wflow 节点树
 * - 保存态：经 model-adapter 转成 SimpleFlowModel，再编译成 BPMN XML 存 bpmnXml，
 *   模型本身内嵌在 process 的 documentation 中，下次打开可无损还原
 * - 已移除 bpmn-js 高级模式：历史 BPMN 产物无法还原成节点串，打开时会提示重新设计
 */
const props = defineProps<{
  /** 待设计的流程 ID（设计功能仅面向已存在的流程） */
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 页面加载/保存中标记 */
const loading = ref(false);
const saving = ref(false);
/** 发布中标记 */
const publishing = ref(false);

/** 简易模式的流程模型（唯一数据源，保存时编译成 BPMN） */
const simpleModel = ref<SimpleFlowModel>(createEmptyModel());

/** 设计器编辑态：wflow 节点树 */
const wflowNodes = ref<WflowNode[]>([]);

/** 转换告警：暂不支持编译的审批规则/条件，保存前拦截提示 */
const wflowWarnings = ref<string[]>([]);

/** 流程业务字段：保存设计时全量回传，避免 upsert 覆盖其他字段 */
const templateDetail = ref<null | TemplateDTO>(null);

/** wflow 节点树 → 简易模型 */
function syncFromWflow(nodes: WflowNode[]): void {
  const { model, warnings } = wflowToSimple(nodes);
  simpleModel.value = model;
  wflowWarnings.value = warnings;
}

/** 模型中指定人员的用户 id（仅纯数字 id 串，表达式规则跳过） */
function collectUserIds(nodes: SimpleFlowNode[]): number[] {
  const ids = new Set<number>();
  const add = (value?: string) => {
    (value ?? '').split(',').forEach((part) => {
      const id = Number(part.trim());
      if (Number.isInteger(id) && id > 0) {
        ids.add(id);
      }
    });
  };
  const walk = (list: SimpleFlowNode[]) => {
    list.forEach((node) => {
      if (node.type === 'approval') {
        add(node.assignee);
        add(node.candidateUsers);
      } else if (node.type === 'cc') {
        add(node.ccUsers);
      }
      node.branches?.forEach((branch) => walk(branch.nodes));
    });
  };
  walk(nodes);
  return [...ids];
}

/**
 * 回显用名称映射：用户/部门/角色/工作组 id → 名称
 * @description 只查模型中实际引用的用户，避免候选人分页导致审批人回显成 id
 */
async function loadNameMaps(model: SimpleFlowModel): Promise<OrgNameMap> {
  const personIds = collectUserIds(model.nodes ?? []);
  const [users, orgTree, roles, groups] = await Promise.all([
    personIds.length
      ? getPersonListApi({ ids: personIds }).catch(() => [])
      : Promise.resolve([]),
    getMdmOrgTreeApi().catch(() => []),
    getRoleListApi().catch(() => []),
    getWorkGroupListApi().catch(() => []),
  ]);
  const userMap = new Map<string, string>();
  users.forEach((user) => {
    userMap.set(String(user.id), user.name);
  });
  const deptMap = new Map<string, string>();
  const walkOrg = (nodes: MdmOrgTreeNode[]) => {
    nodes.forEach((node) => {
      deptMap.set(String(node.id), node.name);
      walkOrg(node.children ?? []);
    });
  };
  walkOrg(orgTree);
  const roleMap = new Map<string, string>();
  roles.forEach((role) => roleMap.set(String(role.id), role.name));
  const groupMap = new Map<string, string>();
  groups.forEach((group) => groupMap.set(String(group.id), group.name));
  return { dept: deptMap, group: groupMap, role: roleMap, user: userMap };
}

/** 简易模型 → wflow 节点树（打开流程时回填，并把审批人/部门/角色 id 补成名称） */
async function syncToWflow(model: SimpleFlowModel): Promise<void> {
  const names = await loadNameMaps(model).catch(() => undefined);
  wflowNodes.value = simpleToWflow(model, names);
  wflowWarnings.value = [];
}

/**
 * 同步条件分支可用的表单字段
 * @description 条件配置的「表单」类别取自 wflow 的 form-interface 字段列表，
 * 未同步时下拉为空；字段按设计器 rule 还原后拍平，仅文本/数字类可用于条件比较
 */
async function syncFormFields(formId?: number): Promise<void> {
  if (!formId) {
    setFormRules([]);
    return;
  }
  try {
    const form = await getFormDetailApi(formId);
    setFormRules((form.items ?? []).map(formItemToRule));
  } catch {
    // 表单字段加载失败不阻塞设计器，条件配置下拉为空
    setFormRules([]);
  }
}

watch(wflowNodes, (nodes) => syncFromWflow(nodes), { deep: true });

/**
 * 模板编码 → 合法 BPMN 元素 id（NCName）
 * @description 模板编码为纯数字，直接作 process id 不合法；该 id 即部署后的
 * Flowable 流程定义 Key，编码创建后不可变，故 Key 稳定
 */
function toBpmnProcessId(code?: string): string {
  const sanitized = (code || 'process').replaceAll(/[^\w.-]/g, '_');
  return /^[A-Za-z_]/.test(sanitized) ? sanitized : `p_${sanitized}`;
}

/** 把简易模型编译成 BPMN XML（process id 取模板编码，保证部署后的流程 Key 稳定） */
function compileForDetail(model: SimpleFlowModel): string {
  const detail = templateDetail.value;
  return compileSimpleModel(model, {
    processId: toBpmnProcessId(detail?.code),
    processName: detail?.name || '审批流程',
  });
}

/** 保存/导出用的 XML */
function buildXml(): string {
  return compileForDetail(simpleModel.value);
}

watch(
  () => props.id,
  async (id) => {
    const valid = id !== undefined && Number.isInteger(id) && id > 0;
    if (!valid) {
      return;
    }
    loading.value = true;
    try {
      const detail = await getTemplateDetailApi(id as number);
      templateDetail.value = detail;
      // 表单字段与流程模型并行加载，条件配置面板打开时字段已就绪
      const formFieldsTask = syncFormFields(detail.formId);

      const parsedModel = parseSimpleModel(detail.bpmnXml);
      if (parsedModel) {
        simpleModel.value = parsedModel;
        await syncToWflow(parsedModel);
      } else {
        // 历史 BPMN 设计产物（或全新流程）：以空白节点串打开，保存后覆盖为节点串模型
        simpleModel.value = createEmptyModel();
        await syncToWflow(simpleModel.value);
        if (detail.bpmnXml) {
          message.warning('该流程为旧版 BPMN 设计，无法还原为节点串，请重新设计后保存');
        }
      }
      await formFieldsTask;
    } catch {
      message.error('流程详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 下载文件 */
function downloadFile(
  content: string,
  fileName: string,
  mimeType: string,
): void {
  const blob = new Blob([content], { type: mimeType });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = fileName;
  document.body.append(anchor);
  anchor.click();
  anchor.remove();
  URL.revokeObjectURL(url);
}

/** 导出 BPMN XML（排查/交付用） */
function exportXml(): void {
  const name = templateDetail.value?.name || 'diagram';
  downloadFile(buildXml(), `${name}.bpmn20.xml`, 'application/xml');
  message.success('XML 导出成功');
}

/**
 * 保存当前设计（不关闭抽屉）
 * @returns 保存后的模板；失败返回 null
 */
async function saveDesign(): Promise<null | TemplateDTO> {
  const detail = templateDetail.value;
  if (!detail) {
    message.error('设计器未初始化');
    return null;
  }
  // 存在无法编译的配置时不落库，避免生成语义不完整的流程
  if (wflowWarnings.value.length > 0) {
    const [first, ...rest] = wflowWarnings.value;
    message.warning(
      `暂不能保存：${first}${rest.length > 0 ? `（另有 ${rest.length} 处问题）` : ''}`,
    );
    return null;
  }
  saving.value = true;
  try {
    // 业务字段全量回传原值，仅更新设计产物（bpmnXml）
    const params: TemplateUpsertParams = {
      bpmnXml: buildXml(),
      categoryId: detail.categoryId as number,
      id: props.id as number,
      name: detail.name as string,
      priority: detail.priority ?? 0,
      status: detail.status ?? 'DRAFT',
    };
    if (detail.description) {
      params.description = detail.description;
    }
    if (detail.icon) {
      params.icon = detail.icon;
    }
    if (detail.formId) {
      params.formId = detail.formId;
    }
    if (detail.startScope) {
      params.startScope = detail.startScope;
    }
    if (detail.dataScopeIds?.length) {
      params.dataScopeIds = detail.dataScopeIds;
    }
    if (detail.ownerPersonId) {
      params.ownerPersonId = detail.ownerPersonId;
      params.ownerPersonName = detail.ownerPersonName ?? undefined;
    }
    const { template } = await upsertTemplateApi(params);
    // 保存仅落库，不会部署；发布后 flowableDefId / version 才更新
    templateDetail.value = template;
    return template;
  } catch (error) {
    console.error('failed to save flow design', error);
    message.error('流程设计保存失败');
    return null;
  } finally {
    saving.value = false;
  }
}

/**
 * 提交流程设计（由抽屉底栏按钮调用）
 * @returns 是否保存成功
 */
async function submit(): Promise<boolean> {
  const saved = await saveDesign();
  if (!saved) {
    return false;
  }
  message.success('流程设计已保存');
  emit('success');
  return true;
}

/**
 * 发布流程定义：先保存当前设计，再部署到 Flowable
 * @description 同一流程编码重复发布会递增版本，flowableDefId 由后端回写
 */
async function publish(): Promise<void> {
  if (!props.id) {
    message.error('流程ID不能为空');
    return;
  }
  const saved = await saveDesign();
  if (!saved) {
    return;
  }
  publishing.value = true;
  try {
    const { template } = await deployTemplateApi(props.id);
    templateDetail.value = template;
    message.success(`发布成功，当前版本 v${template.version ?? 1}`);
  } catch (error) {
    console.error('failed to deploy process definition', error);
    message.error('发布失败，请检查流程设计是否完整');
  } finally {
    publishing.value = false;
  }
}

/** 发布状态文案：未发布 / 已发布 v3 */
const publishLabel = computed(() => {
  const detail = templateDetail.value;
  if (!detail?.flowableDefId) {
    return '未发布';
  }
  return `已发布 v${detail.version ?? 1}`;
});

/** 暴露给抽屉底栏：保存中状态 + 提交方法 */
defineExpose({ saving, submit });
</script>

<template>
  <!-- 注意：Spin 必须包在外层 div 内（antd v4 不会把 class 透传到 Spin 根节点），
       外层 div 承载 scoped 属性，使 :deep 能命中 .ant-spin-nested-loading -->
  <div class="flow-design-root h-full">
    <Spin :spinning="loading">
      <div class="flex h-full flex-col overflow-hidden">
        <!-- 工具栏 -->
        <div class="flow-design-toolbar">
          <div class="flex items-center gap-2">
            <span class="flow-design-toolbar__badge">
              <IconifyIcon icon="lucide:git-branch" />
            </span>
            <span class="text-sm font-medium text-foreground">流程设计</span>
            <span class="hidden text-xs text-muted-foreground sm:inline">
              发起人 → 审批节点 → 结束，点击节点卡片配置规则
            </span>
          </div>

          <div class="ml-auto flex items-center gap-2">
            <Tooltip title="导出 BPMN XML">
              <Button size="small" type="text" @click="exportXml">
                <template #icon>
                  <IconifyIcon icon="lucide:file-code" />
                </template>
              </Button>
            </Tooltip>
            <span class="flow-design-toolbar__status">{{ publishLabel }}</span>
            <Popconfirm
              cancel-text="取消"
              ok-text="发布"
              title="发布后会立即生成新版本并生效，是否继续？"
              @confirm="publish"
            >
              <Button :loading="publishing" size="small" type="primary">
                发布
              </Button>
            </Popconfirm>
          </div>
        </div>

        <!-- 编译告警：不阻塞编辑，但保存会被拦截 -->
        <Alert
          v-if="wflowWarnings.length > 0"
          class="mx-3 mt-2 shrink-0"
          :message="`有 ${wflowWarnings.length} 处配置需要处理`"
          show-icon
          type="warning"
        >
          <template #description>
            <ul class="flow-design-warnings">
              <li v-for="item in wflowWarnings" :key="item">{{ item }}</li>
            </ul>
          </template>
        </Alert>

        <!-- 设计画布 -->
        <div class="flow-design-canvas min-h-0 flex-1 overflow-auto">
          <ProcessDesigner v-model="wflowNodes" />
        </div>
      </div>
    </Spin>
  </div>
</template>

<style scoped>
/* 高度链补全：Spin 内部容器需要占满，否则画布无法撑开 */
.flow-design-root :deep(.ant-spin-nested-loading),
.flow-design-root :deep(.ant-spin-container) {
  height: 100%;
}

.flow-design-toolbar {
  display: flex;
  flex-shrink: 0;
  align-items: center;
  padding: 8px 12px;
  border-bottom: 1px solid hsl(var(--border));
  background: hsl(var(--card));
}

.flow-design-toolbar__badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  font-size: 13px;
  color: hsl(var(--primary));
  background: hsl(var(--primary) / 12%);
  border-radius: 6px;
}

.flow-design-toolbar__status {
  padding: 1px 8px;
  font-size: 12px;
  color: hsl(var(--muted-foreground));
  background: hsl(var(--muted));
  border-radius: 999px;
}

.flow-design-canvas {
  /* 与设计器内部（分支遮挡色块）保持同一底色，避免出现色差 */
  background: var(--el-bg-color-page);
}

.flow-design-warnings {
  padding-left: 16px;
  margin: 0;
  font-size: 12px;
  line-height: 18px;
  list-style: disc;
}
</style>
