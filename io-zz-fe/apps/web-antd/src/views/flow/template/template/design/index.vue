<script setup lang="ts">
import type { TemplateDTO, TemplateUpsertParams } from '#/api';

import { computed, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue';

import { Button, message, Popconfirm, Spin, Tooltip } from 'ant-design-vue';

import { IconifyIcon } from '@vben/icons';

import BpmnModeler from 'bpmn-js/lib/Modeler';

import 'bpmn-js/dist/assets/diagram-js.css';
import 'bpmn-js/dist/assets/bpmn-font/css/bpmn.css';
import 'bpmn-js/dist/assets/bpmn-font/css/bpmn-codes.css';
import 'bpmn-js/dist/assets/bpmn-font/css/bpmn-embedded.css';

import {
  deployTemplateApi,
  getTemplateDetailApi,
  upsertTemplateApi,
} from '#/api';

import customTranslate from './bpmn-translate';
import customControlsModule from './custom-controls';
import flowableModdleDescriptor from './flowable.json';

/**
 * 流程设计器（bpmn-js + Flowable 扩展）
 * @description 卡片式设计器（仿钉钉审批流）：
 * - 自定义渲染器将节点渲染为卡片，Palette/ContextPad 定制为中文圆形按钮
 * - flowable.json moddle 描述符支持 flowable:assignee/candidateUsers 等 Flowable 专有属性
 * - 自定义 translate 模块实现界面汉化
 * - 设计产物（BPMN XML）经 /template/upsert 的 bpmnXml 字段保存，部署时以此为源
 */

/** 待设计的流程 ID（设计功能仅面向已存在的流程） */
const props = defineProps<{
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

/** bpmn-js 容器与实例 */
const canvasContainer = ref<HTMLElement>();
const modeler = shallowRef<InstanceType<typeof BpmnModeler> | null>(null);

/** 画布缩放百分比（跟随 viewbox 变化） */
const zoomLabel = ref('100%');

/** XML 文件导入 input */
const fileInput = ref<HTMLInputElement>();

/** 缓存的流程业务字段：保存设计时全量回传，避免 upsert 覆盖其他字段 */
const templateDetail = ref<null | TemplateDTO>(null);

/** 模型就绪前缓存的待导入 XML */
let pendingXml: string | null = null;

/** 自定义 translate 模块（注入 translate 服务实现汉化） */
const customTranslateModule = {
  translate: ['value', customTranslate],
};

/** XML 特殊字符转义（流程名称等用户输入拼入默认 XML 前必须转义） */
function escapeXml(value: string): string {
  return value
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&apos;');
}

/**
 * 模板编码 → 合法 BPMN 元素 id（NCName）
 * @description BPMN 元素 id 不能以数字开头：模板编码由后端 IdWorker 生成时为纯数字，
 * 直接用作 process id 会被 bpmn-js 判为 illegal ID，导致 <process> 解析被跳过、
 * 报「no process or collaboration to display」。这里将非法字符统一替换为下划线，
 * 首字符非字母/下划线时补 `p_` 前缀。
 * 该 id 即部署后的 Flowable 流程定义 Key；编码创建后不可变，故 Key 保持稳定。
 */
function toBpmnProcessId(code?: string): string {
  const sanitized = (code || 'process').replaceAll(/[^\w.-]/g, '_');
  return /^[A-Za-z_]/.test(sanitized) ? sanitized : `p_${sanitized}`;
}

/**
 * 生成默认审批流程 XML（未设计过时打开设计器的初始内容）
 * @description 流程 id 由模板编码转换而来（部署后即 Flowable 流程定义 Key）；
 * 结构为 发起人 → 审批人 → 结束，节点尺寸为卡片规格（220x64 / 结束 140x44），
 * 与自定义渲染器的卡片视觉一致
 */
function defaultDiagramXml(code?: string, name?: string): string {
  const processId = toBpmnProcessId(code);
  const processName = escapeXml(name || '审批流程');
  return `<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
             xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
             xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI"
             xmlns:omgdc="http://www.omg.org/spec/DD/20100524/DC"
             xmlns:omgdi="http://www.omg.org/spec/DD/20100524/DI"
             xmlns:flowable="http://flowable.org/bpmn"
             targetNamespace="http://www.flowable.org/processdef">
  <process id="${processId}" name="${processName}" isExecutable="true">
    <startEvent id="startEvent1" />
    <userTask id="userTask1" name="审批人" />
    <endEvent id="endEvent1" />
    <sequenceFlow id="flow1" sourceRef="startEvent1" targetRef="userTask1" />
    <sequenceFlow id="flow2" sourceRef="userTask1" targetRef="endEvent1" />
  </process>
  <bpmndi:BPMNDiagram id="BPMNDiagram_${processId}">
    <bpmndi:BPMNPlane id="BPMNPlane_${processId}" bpmnElement="${processId}">
      <bpmndi:BPMNShape id="BPMNShape_startEvent1" bpmnElement="startEvent1">
        <omgdc:Bounds x="200" y="80" width="220" height="64" />
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="BPMNShape_userTask1" bpmnElement="userTask1">
        <omgdc:Bounds x="200" y="200" width="220" height="64" />
      </bpmndi:BPMNShape>
      <bpmndi:BPMNShape id="BPMNShape_endEvent1" bpmnElement="endEvent1">
        <omgdc:Bounds x="240" y="320" width="140" height="44" />
      </bpmndi:BPMNShape>
      <bpmndi:BPMNEdge id="BPMNEdge_flow1" bpmnElement="flow1">
        <omgdi:waypoint x="310" y="144" />
        <omgdi:waypoint x="310" y="200" />
      </bpmndi:BPMNEdge>
      <bpmndi:BPMNEdge id="BPMNEdge_flow2" bpmnElement="flow2">
        <omgdi:waypoint x="310" y="264" />
        <omgdi:waypoint x="310" y="320" />
      </bpmndi:BPMNEdge>
    </bpmndi:BPMNPlane>
  </bpmndi:BPMNDiagram>
</definitions>`;
}

/** 初始化 bpmn-js Modeler（含汉化、自定义 Palette/ContextPad/渲染器） */
function initModeler(): void {
  modeler.value = new BpmnModeler({
    additionalModules: [customControlsModule, customTranslateModule],
    container: canvasContainer.value,
    moddleExtensions: {
      flowable: flowableModdleDescriptor,
    },
  });
}

/**
 * 画布自适应视口
 * @description 容器尚未完成布局（尺寸为 0，如抽屉刚打开）时 zoom('fit-viewport')
 * 会因 scale = 0/宽度 = NaN 抛 `SVGMatrix scale non-finite`，故先等布局就绪再缩放，
 * 最多等待约 1 秒（60 帧）
 */
function zoomToFit(attempts = 60): void {
  const el = canvasContainer.value;
  if (el && el.clientWidth > 0 && el.clientHeight > 0) {
    modeler.value?.get<any>('canvas').zoom('fit-viewport');
    return;
  }
  if (attempts > 0) {
    requestAnimationFrame(() => zoomToFit(attempts - 1));
  }
}

/** 导入 XML 并缩放至适应视口（模型未就绪时缓存，由 onMounted 就绪后重放） */
async function importDiagram(xml: string): Promise<void> {
  const current = modeler.value;
  if (!current) {
    pendingXml = xml;
    return;
  }
  try {
    await current.importXML(xml);
    zoomToFit();
  } catch (error) {
    console.error('could not import BPMN 2.0 diagram', error);
    message.error('无法导入 BPMN 图表，请检查 XML 格式');
  }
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
      // 已设计过回填 BPMN XML；首次进入生成默认审批流程
      await importDiagram(
        detail.bpmnXml || defaultDiagramXml(detail.code, detail.name),
      );
    } catch {
      message.error('流程详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

onMounted(() => {
  initModeler();
  // 缩放百分比：跟随画布 viewbox 变化刷新
  modeler.value
    ?.get<any>('eventBus')
    .on('canvas.viewbox.changed', () => {
      const viewbox = modeler.value?.get<any>('canvas').viewbox();
      zoomLabel.value = viewbox
        ? `${Math.round(viewbox.scale * 100)}%`
        : '100%';
    });
  // 详情加载早于模型就绪时，重放缓存的 XML
  if (pendingXml) {
    const xml = pendingXml;
    pendingXml = null;
    void importDiagram(xml);
  }
});

onBeforeUnmount(() => {
  modeler.value?.destroy();
  modeler.value = null;
});

/** 触发文件选择（导入 BPMN XML） */
function triggerFileInput(): void {
  fileInput.value?.click();
}

/** 读取本地 XML 文件并导入 */
async function handleFileChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  if (!file) {
    return;
  }
  try {
    const xml = await file.text();
    await importDiagram(xml);
    message.success('文件导入成功');
  } catch (error) {
    console.error('failed to read BPMN file', error);
    message.error('文件读取失败');
  } finally {
    // 重置 input，允许重复选择同一文件
    input.value = '';
  }
}

/** 下载文件 */
function downloadFile(content: string, fileName: string, mimeType: string): void {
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

/** 导出 BPMN XML */
async function exportXml(): Promise<void> {
  const current = modeler.value;
  if (!current) {
    return;
  }
  try {
    const { xml } = await current.saveXML({ format: true });
    if (!xml) {
      message.error('XML 导出失败');
      return;
    }
    const name = templateDetail.value?.name || 'diagram';
    downloadFile(xml, `${name}.bpmn20.xml`, 'application/xml');
    message.success('XML 导出成功');
  } catch (error) {
    console.error('could not save BPMN 2.0 diagram', error);
    message.error('XML 导出失败');
  }
}

/** 导出 SVG 图片 */
async function exportSvg(): Promise<void> {
  const current = modeler.value;
  if (!current) {
    return;
  }
  try {
    const { svg } = await current.saveSVG();
    const name = templateDetail.value?.name || 'diagram';
    downloadFile(svg, `${name}.svg`, 'image/svg+xml');
    message.success('SVG 导出成功');
  } catch (error) {
    console.error('could not save SVG', error);
    message.error('SVG 导出失败');
  }
}

/** 撤销 / 重做 */
function undo(): void {
  modeler.value?.get<any>('commandStack').undo();
}

function redo(): void {
  modeler.value?.get<any>('commandStack').redo();
}

/** 缩放 */
function zoomIn(): void {
  modeler.value?.get<any>('zoomScroll').stepZoom(1);
}

function zoomOut(): void {
  modeler.value?.get<any>('zoomScroll').stepZoom(-1);
}

function zoomReset(): void {
  modeler.value?.get<any>('canvas').zoom('fit-viewport');
}

/**
 * 保存当前设计（不关闭抽屉）
 * @returns 保存后的模板；失败返回 null
 */
async function saveDesign(): Promise<null | TemplateDTO> {
  const current = modeler.value;
  const detail = templateDetail.value;
  if (!current || !detail) {
    message.error('设计器未初始化');
    return null;
  }
  saving.value = true;
  try {
    const { xml } = await current.saveXML({ format: true });
    if (!xml) {
      message.error('获取流程 XML 失败');
      return null;
    }
    // 业务字段全量回传原值，仅更新设计产物（bpmnXml），避免覆盖其他字段
    const params: TemplateUpsertParams = {
      bpmnXml: xml,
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
    if (detail.ownerId) {
      params.ownerId = detail.ownerId;
      params.ownerName = detail.ownerName ?? undefined;
    }
    const { template } = await upsertTemplateApi(params);
    // 保存仅落库，不会部署；发布后 flowableDefId / version 才更新
    templateDetail.value = template;
    return template;
  } catch (error) {
    console.error('failed to save BPMN design', error);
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
 * 发布流程定义：先保存当前设计（保证发布内容与画布一致），再部署到 Flowable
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
        <div class="flex flex-wrap items-center gap-1 border-b border-border px-3 py-2">
          <Button size="small" @click="triggerFileInput">
            <template #icon>
              <IconifyIcon icon="lucide:folder-open" />
            </template>
            导入
          </Button>
          <input
            ref="fileInput"
            accept=".bpmn,.xml"
            class="hidden"
            type="file"
            @change="handleFileChange"
          />
          <Button size="small" @click="exportXml">
            <template #icon>
              <IconifyIcon icon="lucide:file-code" />
            </template>
            导出 XML
          </Button>
          <Button size="small" @click="exportSvg">
            <template #icon>
              <IconifyIcon icon="lucide:file-image" />
            </template>
            导出 SVG
          </Button>

          <div class="mx-1 h-5 w-px shrink-0 bg-border" />

          <Tooltip title="撤销">
            <Button size="small" type="text" @click="undo">
              <template #icon>
                <IconifyIcon icon="lucide:undo-2" />
              </template>
            </Button>
          </Tooltip>
          <Tooltip title="重做">
            <Button size="small" type="text" @click="redo">
              <template #icon>
                <IconifyIcon icon="lucide:redo-2" />
              </template>
            </Button>
          </Tooltip>

          <div class="mx-1 h-5 w-px shrink-0 bg-border" />

          <Tooltip title="放大">
            <Button size="small" type="text" @click="zoomIn">
              <template #icon>
                <IconifyIcon icon="lucide:zoom-in" />
              </template>
            </Button>
          </Tooltip>
          <span class="w-12 shrink-0 text-center text-xs text-muted-foreground tabular-nums">
            {{ zoomLabel }}
          </span>
          <Tooltip title="缩小">
            <Button size="small" type="text" @click="zoomOut">
              <template #icon>
                <IconifyIcon icon="lucide:zoom-out" />
              </template>
            </Button>
          </Tooltip>
          <Tooltip title="重置">
            <Button size="small" type="text" @click="zoomReset">
              <template #icon>
                <IconifyIcon icon="lucide:rotate-ccw" />
              </template>
            </Button>
          </Tooltip>

          <!-- 发布：保存当前设计并部署到 Flowable（版本递增） -->
          <div class="ml-auto flex items-center gap-2">
            <span class="text-xs text-muted-foreground">{{ publishLabel }}</span>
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

        <!-- 画布（占满工具栏以下全部空间） -->
        <div
          ref="canvasContainer"
          class="bpmn-canvas bpmn-canvas--dot relative flex-1 overflow-hidden"
        />
      </div>
    </Spin>
  </div>
</template>

<style scoped>
/*
 * 高度链补全：antd v4 的 Spin 不会把 class 透传到根节点，且
 * .ant-spin-nested-loading / .ant-spin-container 默认 height:auto，
 * 会打断外层 h-full 传递，导致画布 flex-1 塌陷为 0 高度（空白）。
 * 这两层必须显式撑满，内层 div h-full 才能拿到确定高度。
 */
:deep(.ant-spin-nested-loading),
:deep(.ant-spin-container) {
  height: 100%;
}

/* 画布点阵背景（仿钉钉设计器视觉） */
.bpmn-canvas {
  background-color: #f7f9fc;
}

.bpmn-canvas--dot {
  background-image: radial-gradient(circle, #cdd6e4 1.1px, transparent 1.1px);
  background-size: 16px 16px;
}

/* ContextPad：圆形蓝色添加入口 + 删除按钮（仿截图 + 按钮） */
::deep(.djs-context-pad .group) {
  margin: 0 2px;
}

::deep(.djs-context-pad .entry) {
  align-items: center;
  background: #2e6be6;
  border-radius: 50%;
  box-shadow: 0 1px 4px rgb(46 107 230 / 35%);
  color: #fff;
  display: inline-flex;
  height: 24px;
  justify-content: center;
  padding: 0;
  width: 24px;
}

::deep(.djs-context-pad .entry:hover) {
  background: #1d5bd6;
}

::deep(.djs-context-pad .entry.ctx-delete) {
  background: #fff;
  color: #ef4444;
}

::deep(.djs-context-pad .entry.ctx-delete:hover) {
  background: #fef2f2;
}

/* Palette 单列布局（默认横向铺开，审批流入口较多时改纵向更聚焦） */
:deep(.djs-palette) {
  background: hsl(var(--card));
  border: 1px solid hsl(var(--border));
  border-radius: 8px;
  box-shadow: 0 2px 8px rgb(15 23 42 / 8%);
  left: 16px;
  padding: 6px 0;
  top: 16px;
  width: 52px;
}

:deep(.djs-palette .group),
:deep(.djs-palette-entries) {
  align-items: center;
  display: flex;
  flex-direction: column;
  width: 100%;
}

:deep(.djs-palette .entry) {
  align-items: center;
  border-radius: 4px;
  display: flex;
  float: none !important;
  height: 40px;
  justify-content: center;
  margin: 2px 0;
  width: 40px;
}

:deep(.djs-palette .entry:hover) {
  background-color: hsl(var(--accent));
}

:deep(.djs-palette .separator) {
  background: hsl(var(--border));
  border: none;
  float: none;
  height: 1px;
  margin: 4px 0;
  width: 80%;
}
</style>

<!--
  卡片全局样式（非 scoped）
  说明：卡片内容渲染在 SVG foreignObject 内（JS 动态创建），scoped 样式无法渗透，
  必须以全局样式注入；类名统一 flow-node-card 前缀，仅流程设计器使用。
-->
<style>
/* 卡片容器：不响应事件，事件由下方透明矩形承接 */
.flow-node-card-wrap {
  width: 100%;
  height: 100%;
  pointer-events: none;
}

.flow-node-card {
  display: flex;
  align-items: center;
  gap: 10px;
  box-sizing: border-box;
  width: 100%;
  height: 100%;
  padding: 0 12px;
  border: 1px solid #e3e8ef;
  border-radius: 8px;
  background: #fff;
  box-shadow: 0 1px 3px rgb(15 23 42 / 8%);
  color: #1f2937;
  font-size: 13px;
  line-height: 1.4;
  user-select: none;
}

/* 选中态：蓝色描边（selected 标记由 diagram-js 添加到 visual gfx） */
.djs-visual.selected .flow-node-card,
.djs-element.selected .flow-node-card {
  border-color: #2e6be6;
  box-shadow: 0 0 0 2px rgb(46 107 230 / 18%);
}

.flow-node-card__icon {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 6px;
  background: #eef4ff;
  color: #2e6be6;
}

.flow-node-card__icon svg {
  width: 15px;
  height: 15px;
}

.flow-node-card--condition .flow-node-card__icon {
  background: #fff7e8;
  color: #d46b08;
}

.flow-node-card--copy .flow-node-card__icon {
  background: #ecfdf5;
  color: #059669;
}

.flow-node-card__body {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.flow-node-card__title {
  overflow: hidden;
  font-weight: 500;
  line-height: 18px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.flow-node-card__desc {
  overflow: hidden;
  color: #8a94a6;
  font-size: 12px;
  line-height: 16px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.flow-node-card__badge {
  flex: none;
  padding: 1px 8px;
  border: 1px solid #dbe3f0;
  border-radius: 4px;
  background: #f4f7fb;
  color: #5b6b82;
  font-size: 12px;
  line-height: 18px;
}

.flow-node-card__badge.is-orange {
  border-color: #ffd591;
  background: #fff7e8;
  color: #d46b08;
}
</style>
