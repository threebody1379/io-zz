/**
 * 自定义 ContextPad 提供者（仿钉钉样式）
 * @description 完全覆盖默认 contextPadProvider：选中节点后仅显示圆形蓝色添加入口
 * （审批人/抄送人/条件/结束）与删除按钮，不再展示 BPMN 全量替换/连接操作。
 */

import type { NodeCardKind } from './node-cards';
import { NODE_CARD_LABELS, NODE_CARD_SIZES } from './node-cards';

/** ContextPad 条目（hover/dragstart 可选） */
interface ContextPadEntry {
  action: {
    click: (event: Event, target: any) => void;
    dragstart?: (event: Event, element: any) => void;
  };
  className: string;
  group: string;
  title: string;
}

/** 添加入口：节点类型 + bpmn-font 图标类 */
const APPEND_ENTRIES: { className: string; kind: NodeCardKind }[] = [
  { className: 'bpmn-icon-user-task', kind: 'approval' },
  { className: 'bpmn-icon-service-task', kind: 'copy' },
  { className: 'bpmn-icon-gateway-xor', kind: 'condition' },
  { className: 'bpmn-icon-end-event-none', kind: 'end' },
];

/** 节点类型 → BPMN 元素类型 */
const NODE_TYPES: Record<NodeCardKind, string> = {
  start: 'bpmn:StartEvent',
  approval: 'bpmn:UserTask',
  copy: 'bpmn:ServiceTask',
  condition: 'bpmn:ExclusiveGateway',
  end: 'bpmn:EndEvent',
};

export default class CustomContextPadProvider {
  static $inject = [
    'config',
    'contextPad',
    'modeling',
    'create',
    'elementFactory',
    'injector',
    'translate',
  ];

  private autoPlace: {
    append: (element: any, shape: any) => void;
  } | null = null;

  constructor(
    config: { autoPlace?: boolean },
    contextPad: { registerProvider: (provider: unknown) => void },
    private modeling: { removeElements: (elements: any[]) => void },
    private create: {
      start: (event: Event, shape: any, element?: any) => void;
    },
    private elementFactory: {
      createShape: (options: Record<string, unknown>) => any;
    },
    injector: { get: (name: string, strict?: boolean) => any },
    private translate: (key: string) => string,
  ) {
    if (config.autoPlace !== false) {
      this.autoPlace = injector.get('autoPlace', false);
    }
    contextPad.registerProvider(this);
  }

  /** 追加节点（自动布局优先，否则以手动创建落点） */
  private appendNode(event: Event, element: any, kind: NodeCardKind): void {
    const size = NODE_CARD_SIZES[kind];
    const shape = this.elementFactory.createShape({
      height: size.height,
      type: NODE_TYPES[kind],
      width: size.width,
    });
    if (this.autoPlace) {
      this.autoPlace.append(element, shape);
    } else {
      this.create.start(event, shape, element);
    }
  }

  getContextPadEntries(element: any): Record<string, ContextPadEntry> {
    // 仅节点显示操作入口；连线（waypoints）/根元素不显示
    if (!element?.businessObject || element?.waypoints) {
      return {};
    }

    const entries: Record<string, ContextPadEntry> = {};

    APPEND_ENTRIES.forEach(({ className, kind }) => {
      const action = (event: Event, target: any) =>
        this.appendNode(event, target, kind);
      entries[`append.${kind}`] = {
        action: { click: action, dragstart: action },
        className: `ctx-append ${className}`,
        group: 'append',
        title: `添加${NODE_CARD_LABELS[kind]}`,
      };
    });

    // 删除：diagram-js 点击回调第二参为当前元素（单个），不是数组
    entries.delete = {
      action: {
        click: (_event, element: any) =>
          this.modeling.removeElements([element]),
      },
      className: 'ctx-delete bpmn-icon-trash',
      group: 'edit',
      title: this.translate('Delete'),
    };

    return entries;
  }
}
