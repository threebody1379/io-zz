/**
 * 自定义控制模块（仿钉钉卡片样式）
 * @description 作为整体注入 modeler 的 additionalModules，覆盖 bpmn-js 三组默认服务：
 * - bpmnRenderer：卡片式节点渲染 + 细灰连线
 * - paletteProvider：审批流节点 Palette（发起人/审批人/抄送人/条件/结束）
 * - contextPadProvider：圆形蓝色添加入口 + 删除
 * didi 后注册同名服务覆盖先注册（additionalModules 在默认模块之后处理）。
 */
import CustomContextPadProvider from './custom-context-pad-provider';
import CustomOutlineProvider from './custom-outline-provider';
import CustomPaletteProvider from './custom-palette-provider';
import CustomRenderer from './custom-renderer';

export default {
  __init__: [
    'bpmnRenderer',
    'paletteProvider',
    'contextPadProvider',
    'customOutlineProvider',
  ],
  bpmnRenderer: ['type', CustomRenderer],
  contextPadProvider: ['type', CustomContextPadProvider],
  customOutlineProvider: ['type', CustomOutlineProvider],
  paletteProvider: ['type', CustomPaletteProvider],
};
