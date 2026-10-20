/**
 * 自定义 BPMN 渲染器（仿钉钉卡片样式）
 * @description 覆盖 bpmn-js 默认渲染：
 * - 节点（发起人/审批人/抄送人/条件/结束）渲染为白色圆角卡片（SVG foreignObject + HTML）
 * - 顺序连线改为细灰线，贴近截图风格
 * - 通过覆盖 this.handlers 中对应类型的绘制函数实现（handlers 为直接映射表）
 */

import BpmnRenderer from 'bpmn-js/lib/draw/BpmnRenderer';

import type { NodeCardContent, NodeCardKind } from './node-cards';
import { cardHtml } from './node-cards';

const SVG_NS = 'http://www.w3.org/2000/svg';
const XHTML_NS = 'http://www.w3.org/1999/xhtml';

/** 连线颜色（细灰线） */
const CONNECTION_COLOR = '#9aa5b5';
const CONNECTION_WIDTH = 1.5;

/** 绘制函数签名（bpmn-js handlers 项） */
type ShapeHandler = (
  parentGfx: any,
  element: any,
  attrs?: any,
) => SVGElement;

/** 创建 SVG 元素 */
function createSvg<K extends keyof SVGElementTagNameMap>(
  tag: K,
): SVGElementTagNameMap[K] {
  return document.createElementNS(SVG_NS, tag);
}

/** 绘制卡片节点（透明矩形承接事件 + foreignObject 承载富文本） */
function drawCard(
  parentGfx: any,
  element: any,
  kind: NodeCardKind,
  content: NodeCardContent,
): SVGGElement {
  // 注意：parentGfx 已平移到元素位置，子元素必须用 (0,0) 相对坐标；
  // 用 element.x/y（绝对坐标）会造成双重偏移，卡片渲染到 2 倍坐标处
  const { height, width } = element;
  const group = createSvg('g');

  // 命中区域：透明矩形（fill:transparent 仍可命中），承接点击/拖拽
  const hitArea = createSvg('rect');
  hitArea.setAttribute('x', '0');
  hitArea.setAttribute('y', '0');
  hitArea.setAttribute('width', String(width));
  hitArea.setAttribute('height', String(height));
  hitArea.setAttribute('fill', 'transparent');
  hitArea.setAttribute('pointer-events', 'all');
  group.append(hitArea);

  // 富文本内容：foreignObject + XHTML div（内部 pointer-events:none，事件落到下方矩形）
  const foreignObject = createSvg('foreignObject');
  foreignObject.setAttribute('x', '0');
  foreignObject.setAttribute('y', '0');
  foreignObject.setAttribute('width', String(width));
  foreignObject.setAttribute('height', String(height));
  const wrap = document.createElementNS(XHTML_NS, 'div');
  wrap.setAttribute('class', 'flow-node-card-wrap');
  wrap.innerHTML = cardHtml(kind, content);
  foreignObject.append(wrap);
  group.append(foreignObject);

  parentGfx.append(group);
  return group;
}

/** 读取 businessObject 属性（moddle 元素直接属性访问） */
function boOf(element: any): any {
  return element.businessObject ?? {};
}

/** 取非空字符串属性 */
function strOf(bo: any, name: string): string {
  const value = bo?.[name];
  return typeof value === 'string' ? value.trim() : '';
}

/** 发起人卡片内容 */
function startContent(element: any): NodeCardContent {
  const bo = boOf(element);
  const users = strOf(bo, 'candidateStarterUsers');
  const groups = strOf(bo, 'candidateStarterGroups');
  let desc = '所有人';
  if (users) {
    desc = `指定成员: ${users}`;
  } else if (groups) {
    desc = `指定部门: ${groups}`;
  }
  return { desc, title: '发起人' };
}

/** 审批人卡片内容 */
function approvalContent(element: any): NodeCardContent {
  const bo = boOf(element);
  const assignee = strOf(bo, 'assignee');
  const candidateUsers = strOf(bo, 'candidateUsers');
  const candidateGroups = strOf(bo, 'candidateGroups');
  let desc = '未设置审批人';
  if (assignee) {
    desc = `指定成员: ${assignee}`;
  } else if (candidateUsers) {
    desc = `候选用户: ${candidateUsers}`;
  } else if (candidateGroups) {
    desc = `候选组: ${candidateGroups}`;
  }
  return { desc, title: strOf(bo, 'name') || '审批人' };
}

/** 抄送人卡片内容（ServiceTask 承载） */
function copyContent(element: any): NodeCardContent {
  const bo = boOf(element);
  const delegateExpression = strOf(bo, 'delegateExpression');
  const expression = strOf(bo, 'expression');
  return {
    desc: delegateExpression || expression || '未设置抄送人',
    title: strOf(bo, 'name') || '抄送人',
  };
}

/** 条件卡片内容（排他网关 + 分支信息徽章） */
function conditionContent(element: any): NodeCardContent {
  const bo = boOf(element);
  const outgoing: any[] = Array.isArray(bo.outgoing) ? bo.outgoing : [];
  const branchCount = outgoing.length;
  return {
    badge: branchCount > 0 ? `${branchCount} 分支` : undefined,
    badgeTone: 'orange',
    desc: branchCount > 0 ? '按条件进入对应分支' : '未设置条件',
    title: strOf(bo, 'name') || '条件',
  };
}

/** 结束卡片内容 */
function endContent(element: any): NodeCardContent {
  const bo = boOf(element);
  return { title: strOf(bo, 'name') || '结束' };
}

/** 卡片节点类型 → BPMN 元素类型 */
const CARD_HANDLERS: Record<string, { content: (element: any) => NodeCardContent; kind: NodeCardKind }> = {
  'bpmn:StartEvent': { content: startContent, kind: 'start' },
  'bpmn:UserTask': { content: approvalContent, kind: 'approval' },
  'bpmn:ServiceTask': { content: copyContent, kind: 'copy' },
  'bpmn:ExclusiveGateway': { content: conditionContent, kind: 'condition' },
  'bpmn:EndEvent': { content: endContent, kind: 'end' },
};

export default class CustomRenderer extends BpmnRenderer {
  static override $inject = [
    'config.bpmnRenderer',
    'eventBus',
    'styles',
    'pathMap',
    'canvas',
    'textRenderer',
  ];

  constructor(
    config: any,
    eventBus: any,
    styles: any,
    pathMap: any,
    canvas: any,
    textRenderer: any,
  ) {
    super(config, eventBus, styles, pathMap, canvas, textRenderer);

    // handlers 为 BpmnRenderer 实例上的直接映射表，覆盖对应类型的绘制函数即可
    const handlers = this.handlers as unknown as Record<string, ShapeHandler>;

    // 顺序连线：细灰线
    const originalSequenceFlow = handlers['bpmn:SequenceFlow'];
    if (originalSequenceFlow) {
      handlers['bpmn:SequenceFlow'] = (parentGfx, element, attrs) => {
        const path = originalSequenceFlow(parentGfx, element, attrs);
        path.setAttribute('stroke', CONNECTION_COLOR);
        path.setAttribute('stroke-width', String(CONNECTION_WIDTH));
        return path;
      };
    }

    // 卡片节点
    Object.entries(CARD_HANDLERS).forEach(([type, { content, kind }]) => {
      handlers[type] = (parentGfx, element) =>
        drawCard(parentGfx, element, kind, content(element));
    });

    // 外部标签抑制：卡片节点的名称已在卡片内渲染，事件/网关的默认外部标签会造成重复
    const originalLabel = handlers.label;
    if (originalLabel) {
      handlers.label = (parentGfx, element, attrs) => {
        const target = element.labelTarget;
        if (target && CARD_HANDLERS[target.type]) {
          return createSvg('g');
        }
        return originalLabel(parentGfx, element, attrs);
      };
    }
  }
}
