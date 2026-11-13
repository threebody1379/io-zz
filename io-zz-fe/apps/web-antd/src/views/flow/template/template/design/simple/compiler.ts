/**
 * 简易流程模型 ↔ BPMN XML
 * @description 设计态用节点串模型，部署态必须是 BPMN XML：
 * - compileSimpleModel：模型编译成带 DI 的 BPMN（顺序节点直连；分支编译为网关 + 多条分支 + 汇聚网关）
 * - 模型本身以 base64 内嵌到 process 的 documentation，下次打开可无损还原
 * - parseSimpleModel：从 XML 还原模型；parse 不到（历史 BPMN / 高级模式产物）返回 null
 */

import type { SimpleBranch, SimpleFlowModel, SimpleFlowNode } from './model';

import { isGatewayNode, toDelayTimeUnit } from './model';

/** 内嵌模型标记（documentation 前缀） */
export const SIMPLE_MODEL_MARKER = 'ZZ_SIMPLE_MODEL:';

/** 卡片尺寸与布局间距（与设计器卡片视觉一致） */
const NODE_W = 280;
const NODE_H = 88;
const END_W = 180;
const END_H = 52;
const GAP_Y = 90;
const COL_GAP = 60;
const START_Y = 80;
const CENTER_X = 400;

/** 布局元素（画布坐标） */
interface LayoutEl {
  h: number;
  id: string;
  w: number;
  x: number;
  y: number;
}

/** XML 转义（名称/备注等文本） */
function escapeXml(value: string): string {
  return value
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&apos;');
}

/** 合法 BPMN 元素 id（NCName） */
function toElementId(raw: string, fallback: string): string {
  const sanitized = (raw || fallback).replaceAll(/[^\w.-]/g, '_');
  return /^[A-Za-z_]/.test(sanitized) ? sanitized : `n_${sanitized}`;
}

/** UTF-8 字符串 → base64 */
function encodeBase64(text: string): string {
  const bytes = new TextEncoder().encode(text);
  let binary = '';
  bytes.forEach((byte) => {
    binary += String.fromCodePoint(byte);
  });
  return btoa(binary);
}

/** base64 → UTF-8 字符串 */
function decodeBase64(encoded: string): string {
  const binary = atob(encoded);
  const bytes = Uint8Array.from(binary, (char) => char.codePointAt(0) ?? 0);
  return new TextDecoder().decode(bytes);
}

/**
 * 延迟器配置 → 定时器定义
 * @description 固定时长编译为 timeDuration（PT2H / P1D），固定时间编译为 timeDate（ISO-8601）；
 * 配置缺失/非法时兜底 1 小时，避免产出无法部署的 XML（设计器已做必填校验）
 */
function delayTimerOf(node: SimpleFlowNode): { tag: string; value: string } {
  const delay = node.delay;
  if (delay?.mode === 'DATETIME') {
    const dateTime = (delay.dateTime ?? '').trim();
    if (/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2})?$/.test(dateTime)) {
      return { tag: 'timeDate', value: dateTime };
    }
    return { tag: 'timeDuration', value: 'PT1H' };
  }
  const duration = Math.trunc(Number(delay?.duration));
  if (!Number.isFinite(duration) || duration <= 0) {
    return { tag: 'timeDuration', value: 'PT1H' };
  }
  const unit = toDelayTimeUnit(delay?.timeUnit);
  return {
    tag: 'timeDuration',
    value: unit === 'D' ? `P${duration}D` : `PT${duration}${unit}`,
  };
}

/**
 * 审批策略 → approvalPolicy 扩展字段值
 * @description 只序列化非默认项（或签 / 无需签字 / 自动通过 / 本人审批 / 不限时都不写），
 * 后端按节点读取后决定会签计数、无人处理、限时等运行时行为；空串表示无策略
 */
function approvalPolicyOf(node: SimpleFlowNode): string {
  const policy: Record<string, unknown> = {};
  if (node.taskMode && node.taskMode.type !== 'OR') {
    policy.taskMode = { type: node.taskMode.type };
  }
  if (node.needSign === true) {
    policy.needSign = true;
  }
  if (node.noUserHandler) {
    policy.noUserHandler = {
      assigned: node.noUserHandler.assigned ?? '',
      type: node.noUserHandler.type,
    };
  }
  if (node.sameRoot) {
    policy.sameRoot = { type: node.sameRoot.type };
  }
  if (node.timeout?.enable === true) {
    policy.timeout = {
      enable: true,
      time: node.timeout.time ?? 1,
      timeUnit: node.timeout.timeUnit ?? 'M',
      type: node.timeout.type ?? 'TO_PASS',
    };
  }
  return Object.keys(policy).length > 0 ? JSON.stringify(policy) : '';
}

/** 条件表达式：用户未写 ${} 时自动包裹 */
function normalizeExpression(raw?: string): string {
  const value = (raw ?? '').trim();
  if (!value) {
    return '';
  }
  if (value.startsWith('${') || value.startsWith('#{')) {
    return value;
  }
  return `\${${value}}`;
}

/**
 * 编译为 BPMN XML
 * @param model 简易流程模型
 * @param options processId（部署后的流程 Key）/ processName
 */
export function compileSimpleModel(
  model: SimpleFlowModel,
  options: { processId: string; processName: string },
): string {
  const body: string[] = [];
  const shapes: string[] = [];
  const edges: string[] = [];

  let flowSeq = 0;

  const addShape = (element: LayoutEl): void => {
    shapes.push(
      `      <bpmndi:BPMNShape id="BPMNShape_${element.id}" bpmnElement="${element.id}">\n` +
        `        <omgdc:Bounds x="${Math.round(element.x)}" y="${Math.round(element.y)}" width="${element.w}" height="${element.h}" />\n` +
        '      </bpmndi:BPMNShape>',
    );
  };

  /** 两点之间的连线折点（异列走 Z 字形） */
  const waypointsOf = (source: LayoutEl, target: LayoutEl): string => {
    const sourceCx = source.x + source.w / 2;
    const targetCx = target.x + target.w / 2;
    const sourceBottom = source.y + source.h;
    const targetTop = target.y;
    const points: { x: number; y: number }[] = [];
    if (Math.abs(sourceCx - targetCx) < 1) {
      points.push(
        { x: sourceCx, y: sourceBottom },
        { x: targetCx, y: targetTop },
      );
    } else {
      const midY = Math.round(sourceBottom + (targetTop - sourceBottom) / 2);
      points.push(
        { x: sourceCx, y: sourceBottom },
        { x: sourceCx, y: midY },
        { x: targetCx, y: midY },
        { x: targetCx, y: targetTop },
      );
    }
    return points
      .map(
        (point) =>
          `        <omgdi:waypoint x="${Math.round(point.x)}" y="${Math.round(point.y)}" />`,
      )
      .join('\n');
  };

  /** 连线（含可选名称与条件表达式） */
  const connect = (
    source: LayoutEl,
    target: LayoutEl,
    options_: { condition?: string; name?: string } = {},
  ): string => {
    flowSeq += 1;
    const id = `flow_${flowSeq}`;
    const attrs = [
      `id="${id}"`,
      options_.name ? `name="${escapeXml(options_.name)}"` : '',
      `sourceRef="${source.id}"`,
      `targetRef="${target.id}"`,
    ]
      .filter(Boolean)
      .join(' ');

    const condition = options_.condition
      ? `\n      <conditionExpression xsi:type="tFormalExpression"><![CDATA[${options_.condition}]]></conditionExpression>\n    `
      : '';
    body.push(
      condition
        ? `    <sequenceFlow ${attrs}>${condition}</sequenceFlow>`
        : `    <sequenceFlow ${attrs} />`,
    );
    edges.push(
      `      <bpmndi:BPMNEdge id="BPMNEdge_${id}" bpmnElement="${id}">\n${waypointsOf(source, target)}\n      </bpmndi:BPMNEdge>`,
    );
    return id;
  };

  /** 普通节点（审批人 / 抄送人 / 延迟器） */
  const createTaskEl = (
    node: SimpleFlowNode,
    cx: number,
    y: number,
  ): LayoutEl => {
    const id = toElementId(node.id, 'task');
    if (node.type === 'delay') {
      // 延迟器：定时器中间捕获事件，引擎到点后自动向后流转（无需人工处理）
      const timer = delayTimerOf(node);
      body.push(
        `    <intermediateCatchEvent id="${id}" name="${escapeXml(node.name || '延迟器')}">`,
        `      <timerEventDefinition>`,
        `        <${timer.tag}>${escapeXml(timer.value)}</${timer.tag}>`,
        `      </timerEventDefinition>`,
        `    </intermediateCatchEvent>`,
      );
    } else if (node.type === 'cc') {
      // 抄送不产生人工任务：无副作用表达式服务任务，引擎执行后自动流转。
      // 抄送人写入 Flowable field 扩展（本节点流经后即生效），后端据此生成「抄送我的」记录；
      // 同一份抄送人也随模型保存在 documentation 中，供设计态还原
      const ccUsers = (node.ccUsers ?? '').trim();
      body.push(
        `    <serviceTask id="${id}" name="${escapeXml(node.name || '抄送人')}" flowable:expression="\${execution}">`,
        `      <extensionElements>`,
        `        <flowable:field name="ccUsers" stringValue="${escapeXml(ccUsers)}" />`,
        `      </extensionElements>`,
        `    </serviceTask>`,
      );
    } else if (node.autoMode) {
      // 自动通过 / 自动驳回：无需人工，且不依赖任何 Java Bean（避免部署后 Bean 缺失导致启动失败）
      if (node.autoMode === 'refuse') {
        // 自动驳回：先写标记变量，再用终止结束事件结束整个流程实例
        body.push(
          `    <endEvent id="${id}" name="${escapeXml(node.name || '自动驳回')}">`,
          `      <extensionElements>`,
          `        <flowable:executionListener event="start" expression="\${execution.setVariable('wflowAutoResult','REFUSE')}" />`,
          `      </extensionElements>`,
          `      <terminateEventDefinition />`,
          `    </endEvent>`,
        );
      } else {
        // 自动通过：空表达式服务任务，引擎执行后自动流转到下一节点
        body.push(
          `    <serviceTask id="${id}" name="${escapeXml(node.name || '自动通过')}" flowable:expression="\${execution}" />`,
        );
      }
    } else {
      // 发起人自选：变量名约定为 rootSelect_<节点id>，发起时由前端选人写入同名流程变量
      const rootSelectVar = node.rootSelect
        ? `\${rootSelect_${node.id}}`
        : '';
      const attrs = [
        node.assignee ? ` flowable:assignee="${escapeXml(node.assignee)}"` : '',
        node.candidateUsers
          ? ` flowable:candidateUsers="${escapeXml(node.candidateUsers)}"`
          : '',
        node.candidateGroups
          ? ` flowable:candidateGroups="${escapeXml(node.candidateGroups)}"`
          : '',
        rootSelectVar
          ? node.rootSelect?.multiple
            ? ` flowable:candidateUsers="${escapeXml(rootSelectVar)}"`
            : ` flowable:assignee="${escapeXml(rootSelectVar)}"`
          : '',
      ].join('');
      // 扩展字段：办理人的字段权限 + 审批策略（会签 / 无人处理 / 同人处理 / 限时 / 签字），
      // 都挂在 flowable:field 上，后端按 activityId 从 BpmnModel 读取
      const extensions: string[] = [];
      const permissions = node.formPermissions ?? {};
      if (node.handler && Object.keys(permissions).length > 0) {
        extensions.push(
          `        <flowable:field name="formPermissions" stringValue="${escapeXml(JSON.stringify(permissions))}" />`,
        );
      }
      const policy = approvalPolicyOf(node);
      if (policy) {
        extensions.push(
          `        <flowable:field name="approvalPolicy" stringValue="${escapeXml(policy)}" />`,
        );
      }
      if (extensions.length > 0) {
        body.push(
          `    <userTask id="${id}" name="${escapeXml(node.name || '审批人')}"${attrs}>`,
          `      <extensionElements>`,
          ...extensions,
          `      </extensionElements>`,
          `    </userTask>`,
        );
      } else {
        body.push(
          `    <userTask id="${id}" name="${escapeXml(node.name || '审批人')}"${attrs} />`,
        );
      }
    }
    const element: LayoutEl = { h: NODE_H, id, w: NODE_W, x: cx - NODE_W / 2, y };
    addShape(element);
    return element;
  };

  /** 网关元素（布局 + DI，不含 element 定义行） */
  const gatewayElement = (
    node: SimpleFlowNode,
    cx: number,
    y: number,
    suffix: string,
  ): LayoutEl => {
    const element: LayoutEl = {
      h: NODE_H,
      id: `${toElementId(node.id, 'gateway')}_${suffix}`,
      w: NODE_W,
      x: cx - NODE_W / 2,
      y,
    };
    addShape(element);
    return element;
  };

  /** 网关元素定义行（条件网关的默认流出线通过 default 属性指定） */
  const gatewayLine = (
    node: SimpleFlowNode,
    element: LayoutEl,
    defaultFlow?: string,
  ): string => {
    const tag =
      node.type === 'parallel' ? 'parallelGateway' : 'exclusiveGateway';
    const name =
      node.name || (node.type === 'parallel' ? '并行分支' : '条件分支');
    return `    <${tag} id="${element.id}" name="${escapeXml(name)}"${defaultFlow ? ` default="${defaultFlow}"` : ''} />`;
  };

  /** 网关（拆分 / 汇聚） */
  const createGatewayEl = (
    node: SimpleFlowNode,
    cx: number,
    y: number,
    suffix: string,
  ): LayoutEl => {
    const element = gatewayElement(node, cx, y, suffix);
    body.push(gatewayLine(node, element));
    return element;
  };

  /**
   * 布局一条节点链（同一列）
   * @param nodes 链上节点
   * @param startY 起始 y
   * @param cx 列中心 x
   * @param previous 前驱元素（用于首节点连线，可为 null）
   */
  const layoutChain = (
    nodes: SimpleFlowNode[],
    startY: number,
    cx: number,
    previous: LayoutEl | null,
  ): {
    bottom: number;
    first: LayoutEl | null;
    last: LayoutEl | null;
    terminated: boolean;
  } => {
    let y = startY;
    let prev = previous;
    let first: LayoutEl | null = null;
    let last: LayoutEl | null = null;
    let terminated = false;

    for (const node of nodes) {
      if (!isGatewayNode(node)) {
        const element = createTaskEl(node, cx, y);
        if (prev) {
          connect(prev, element);
        }
        first ??= element;
        last = element;
        // 自动驳回是终止节点：后续节点不可达，不再生成（也不能有出线）
        if (node.autoMode === 'refuse') {
          terminated = true;
          break;
        }
        prev = element;
        y += NODE_H + GAP_Y;
        continue;
      }

      // 拆分网关：条件分支的 default 要等连线生成后才知道 flow id，
      // 先占位、分支连完再回填，保证网关仍写在它的出线之前
      const splitSlot = body.length;
      body.push('');
      const split = gatewayElement(node, cx, y, 'split');
      if (prev) {
        connect(prev, split);
      }
      first ??= split;

      const branches: SimpleBranch[] = node.branches ?? [];
      const branchTop = y + NODE_H + GAP_Y;
      if (branches.length === 0) {
        // 没有任何分支时直连汇聚网关，避免出现悬空的拆分网关
        const emptyJoin = createGatewayEl(node, cx, branchTop, 'join');
        connect(split, emptyJoin);
        body[splitSlot] = gatewayLine(node, split);
        prev = emptyJoin;
        last = emptyJoin;
        y = branchTop + NODE_H + GAP_Y;
        continue;
      }
      const laidBranches = branches.map((branch, index) => {
        const branchCx =
          cx + (index - (branches.length - 1) / 2) * (NODE_W + COL_GAP);
        return layoutChain(branch.nodes, branchTop, branchCx, null);
      });
      const maxBottom = Math.max(
        branchTop,
        ...laidBranches.map((item) => item.bottom),
      );

      // 默认分支：条件分支中最后一个未配表达式的分支（与设计器「默认条件固定在最后」一致），
      // 编译为网关 default 流出线，其余分支只能靠条件命中，避免无条件流出线抢走流转
      const conditions =
        node.type === 'condition'
          ? branches.map(
              (branch) => normalizeExpression(branch.expression) || undefined,
            )
          : [];
      const defaultIndex =
        node.type === 'condition' ? conditions.lastIndexOf(undefined) : -1;

      // 全部分支都以终止结束事件收尾时汇聚网关不可达：不再生成，流程在此终结
      const allTerminated = laidBranches.every((item) => item.terminated);
      const joinY = maxBottom + GAP_Y;
      const join = allTerminated
        ? null
        : createGatewayEl(node, cx, joinY, 'join');
      let defaultFlow: string | undefined;

      branches.forEach((branch, index) => {
        const laid = laidBranches[index];
        const target = laid?.first ?? join;
        if (!target) {
          return;
        }
        const flowId = connect(split, target, {
          condition: conditions[index],
          name: branch.name,
        });
        if (index === defaultIndex) {
          defaultFlow = flowId;
        }
        // 终止结束事件不能有出线：该分支已结束整个流程实例，不再连汇聚网关
        if (join && laid?.last && !laid.terminated) {
          connect(laid.last, join);
        }
      });
      body[splitSlot] = gatewayLine(node, split, defaultFlow);

      if (!join) {
        // 全部分支终止：整条链到此结束，外层不再补结束节点
        terminated = true;
        last = laidBranches.reduce<LayoutEl | null>(
          (acc, item) =>
            item.last && (!acc || item.last.y > acc.y) ? item.last : acc,
          null,
        );
        break;
      }

      prev = join;
      last = join;
      y = joinY + NODE_H + GAP_Y;
    }

    return { bottom: last ? last.y + last.h : startY, first, last, terminated };
  };

  // 发起人
  const startEl: LayoutEl = {
    h: NODE_H,
    id: 'startEvent1',
    w: NODE_W,
    x: CENTER_X - NODE_W / 2,
    y: START_Y,
  };
  // flowable:initiator 会让引擎在发起时把当前登录人写入 initiator 变量，
  // ${initiator} 与 wflowAssignee 表达式都依赖它
  body.push(
    '    <startEvent id="startEvent1" name="发起人" flowable:initiator="initiator" />',
  );
  addShape(startEl);

  // 主链
  const chain = layoutChain(model.nodes, START_Y + NODE_H + GAP_Y, CENTER_X, startEl);

  // 结束：链尾是自动驳回（终止结束事件）时不再补主结束节点
  if (!chain.terminated) {
    const endY = (chain.last ? chain.last.y + chain.last.h : START_Y + NODE_H) + GAP_Y;
    const endEl: LayoutEl = {
      h: END_H,
      id: 'endEvent1',
      w: END_W,
      x: CENTER_X - END_W / 2,
      y: endY,
    };
    body.push('    <endEvent id="endEvent1" name="结束" />');
    addShape(endEl);
    connect(chain.last ?? startEl, endEl);
  }

  const documentation = `    <documentation>${SIMPLE_MODEL_MARKER}${encodeBase64(JSON.stringify(model))}</documentation>`;

  return `<?xml version="1.0" encoding="UTF-8"?>
<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
             xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
             xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI"
             xmlns:omgdc="http://www.omg.org/spec/DD/20100524/DC"
             xmlns:omgdi="http://www.omg.org/spec/DD/20100524/DI"
             xmlns:flowable="http://flowable.org/bpmn"
             targetNamespace="http://www.flowable.org/processdef">
  <process id="${escapeXml(options.processId)}" name="${escapeXml(options.processName)}" isExecutable="true">
${documentation}
${body.join('\n')}
  </process>
  <bpmndi:BPMNDiagram id="BPMNDiagram_${escapeXml(options.processId)}">
    <bpmndi:BPMNPlane id="BPMNPlane_${escapeXml(options.processId)}" bpmnElement="${escapeXml(options.processId)}">
${shapes.join('\n')}
${edges.join('\n')}
    </bpmndi:BPMNPlane>
  </bpmndi:BPMNDiagram>
</definitions>`;
}

/** 从 BPMN XML 还原模型（仅识别 compileSimpleModel 的产物） */
export function parseSimpleModel(xml?: null | string): null | SimpleFlowModel {
  if (!xml) {
    return null;
  }
  const matched =
    /<(?:\w+:)?documentation>\s*([\s\S]*?)\s*<\/(?:\w+:)?documentation>/.exec(
      xml,
    );
  const text = matched?.[1];
  if (!text || !text.startsWith(SIMPLE_MODEL_MARKER)) {
    return null;
  }
  try {
    const decoded = decodeBase64(text.slice(SIMPLE_MODEL_MARKER.length).trim());
    const model = JSON.parse(decoded) as SimpleFlowModel;
    return Array.isArray(model?.nodes) ? model : null;
  } catch {
    return null;
  }
}

/** 移除内嵌模型（高级 BPMN 模式保存时调用，避免与节点串模型不一致） */
export function stripSimpleModel(xml: string): string {
  return xml.replaceAll(
    /<(?:\w+:)?documentation>\s*ZZ_SIMPLE_MODEL:[\s\S]*?<\/(?:\w+:)?documentation>\s*/g,
    '',
  );
}
