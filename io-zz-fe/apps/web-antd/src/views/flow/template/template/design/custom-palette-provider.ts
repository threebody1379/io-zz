/**
 * 自定义 Palette 提供者（仿钉钉样式）
 * @description 完全覆盖默认 paletteProvider：仅保留画布工具 + 审批流五个节点入口
 * （发起人/审批人/抄送人/条件/结束），隐藏 BPMN 全量元素，降低误用。
 * 节点以卡片尺寸创建（覆盖 bpmn-js 默认 100x80）。
 */

import type { NodeCardKind } from './node-cards';
import { NODE_CARD_LABELS, NODE_CARD_SIZES } from './node-cards';

/** Palette 条目（字段均为可选，separator 条目仅需 group） */
interface PaletteEntry {
  action?: {
    click?: (event: Event) => void;
    dragstart?: (event: Event) => void;
  };
  className?: string;
  group: string;
  separator?: boolean;
  title?: string;
}

/** 节点类型 → BPMN 元素类型 */
const NODE_TYPES: Record<NodeCardKind, string> = {
  start: 'bpmn:StartEvent',
  approval: 'bpmn:UserTask',
  copy: 'bpmn:ServiceTask',
  condition: 'bpmn:ExclusiveGateway',
  end: 'bpmn:EndEvent',
};

/** 节点类型 → bpmn-font 图标类 */
const NODE_ICON_CLASSES: Record<NodeCardKind, string> = {
  start: 'bpmn-icon-start-event-none',
  approval: 'bpmn-icon-user-task',
  copy: 'bpmn-icon-service-task',
  condition: 'bpmn-icon-gateway-xor',
  end: 'bpmn-icon-end-event-none',
};

export default class CustomPaletteProvider {
  static $inject = [
    'palette',
    'create',
    'elementFactory',
    'spaceTool',
    'lassoTool',
    'handTool',
    'globalConnect',
    'translate',
  ];

  constructor(
    palette: { registerProvider: (provider: unknown) => void },
    private create: { start: (event: Event, shape: unknown) => void },
    private elementFactory: {
      createShape: (options: Record<string, unknown>) => unknown;
    },
    private spaceTool: { activateSelection: (event: Event) => void },
    private lassoTool: { activateSelection: (event: Event) => void },
    private handTool: { activateHand: (event: Event) => void },
    private globalConnect: { start: (event: Event) => void },
    private translate: (key: string) => string,
  ) {
    palette.registerProvider(this);
  }

  /** 工具条目（点击激活，无拖拽） */
  private toolEntry(
    className: string,
    title: string,
    activate: (event: Event) => void,
  ): PaletteEntry {
    return {
      action: { click: activate },
      className,
      group: 'tools',
      title,
    };
  }

  /** 节点条目（点击/拖拽均以卡片尺寸创建） */
  private nodeEntry(kind: NodeCardKind, group: string): PaletteEntry {
    const type = NODE_TYPES[kind];
    const size = NODE_CARD_SIZES[kind];

    // 箭头函数捕获外层 this（避免 this 别名）
    const createListener = (event: Event): void => {
      // createShape 的 width/height 覆盖 bpmn-js 默认尺寸（ElementFactory 后置合并）
      const shape = this.elementFactory.createShape({
        height: size.height,
        type,
        width: size.width,
      });
      this.create.start(event, shape);
    };

    return {
      action: {
        click: createListener,
        dragstart: createListener,
      },
      className: NODE_ICON_CLASSES[kind],
      group,
      title: NODE_CARD_LABELS[kind],
    };
  }

  getPaletteEntries(): Record<string, PaletteEntry> {
    return {
      'hand-tool': this.toolEntry(
        'bpmn-icon-hand-tool',
        this.translate('Activate hand tool'),
        (event) => this.handTool.activateHand(event),
      ),
      'lasso-tool': this.toolEntry(
        'bpmn-icon-lasso-tool',
        this.translate('Activate lasso tool'),
        (event) => this.lassoTool.activateSelection(event),
      ),
      'space-tool': this.toolEntry(
        'bpmn-icon-space-tool',
        this.translate('Activate create/remove space tool'),
        (event) => this.spaceTool.activateSelection(event),
      ),
      'global-connect-tool': this.toolEntry(
        'bpmn-icon-connection-multi',
        this.translate('Activate global connect tool'),
        (event) => this.globalConnect.start(event),
      ),
      'tool-separator': { group: 'tools', separator: true },
      'create.start-event': this.nodeEntry('start', 'event'),
      'create.user-task': this.nodeEntry('approval', 'activity'),
      'create.service-task': this.nodeEntry('copy', 'activity'),
      'create.exclusive-gateway': this.nodeEntry('condition', 'gateway'),
      'create.end-event': this.nodeEntry('end', 'event'),
    };
  }
}
