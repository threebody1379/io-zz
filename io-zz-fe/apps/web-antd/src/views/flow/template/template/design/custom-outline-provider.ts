/**
 * 自定义选中框提供者（卡片节点统一矩形）
 * @description bpmn-js 默认对事件返回圆形选中框（r = 宽度/2）、对网关返回旋转 45° 的
 * 矩形，与宽卡片形态不符（结束节点会套一个大圆）。此处以高优先级注册，
 * 让卡片节点统一返回贴合卡片的圆角矩形；其他元素返回 undefined 交给默认实现。
 */

/** 卡片节点尺寸外的描边留白（与 diagram-js 默认一致） */
const OUTLINE_OFFSET = 5;

/** 卡片节点类型 → 使用矩形选中框 */
const CARD_TYPES = new Set([
  'bpmn:StartEvent',
  'bpmn:UserTask',
  'bpmn:ServiceTask',
  'bpmn:ExclusiveGateway',
  'bpmn:EndEvent',
]);

/** 选中框服务（diagram-js Outline） */
interface OutlineService {
  registerProvider: (priority: number, provider: unknown) => void;
}

/** 样式服务（diagram-js Styles） */
interface StylesService {
  cls: (name: string, extra: string[]) => Record<string, string>;
}

/** 优先于 bpmn-js 默认 provider（默认 1000） */
const PROVIDER_PRIORITY = 2000;

const SVG_NS = 'http://www.w3.org/2000/svg';

export default class CustomOutlineProvider {
  static $inject = ['outline', 'styles'];

  private styles: StylesService;

  constructor(outline: OutlineService, styles: StylesService) {
    this.styles = styles;
    outline.registerProvider(PROVIDER_PRIORITY, this);
  }

  /**
   * 返回卡片节点的矩形选中框
   * @returns 非卡片节点返回 undefined，由默认 provider 接管
   */
  getOutline(element: any): SVGElement | undefined {
    if (!CARD_TYPES.has(element?.type)) {
      return undefined;
    }

    const outlineStyle = this.styles.cls('djs-outline', ['no-fill']);
    const rect = document.createElementNS(SVG_NS, 'rect');

    Object.entries({
      ...outlineStyle,
      height: element.height + OUTLINE_OFFSET * 2,
      rx: 10,
      width: element.width + OUTLINE_OFFSET * 2,
      x: -OUTLINE_OFFSET,
      y: -OUTLINE_OFFSET,
    }).forEach(([key, value]) => {
      rect.setAttribute(key, String(value));
    });

    return rect;
  }

  /**
   * 元素尺寸变化时的选中框更新
   * @description 返回 false 走 diagram-js 通用矩形更新逻辑（按元素尺寸 + 偏移重算）
   */
  updateOutline(_element: any, _outline: SVGElement): boolean {
    return false;
  }
}
