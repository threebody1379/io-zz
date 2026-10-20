/**
 * bpmn 生态类型补充声明
 * @description bpmn-js 自带类型（bpmn-js/lib/** 可直接 import）；
 * 以下两个包未随包发布类型，这里做最小声明，覆盖流程设计器用到的 API。
 */

declare module '@bpmn-io/properties-panel' {
  import type { FunctionComponent } from 'vue';

  /** TextFieldEntry 配置项 */
  export interface TextFieldEntryOptions {
    /** 防抖函数（由 debounceInput 服务提供） */
    debounce?: (fn: () => void) => () => void;
    /** 字段说明 */
    description?: string;
    /** 当前元素 */
    element: unknown;
    /** 取值 */
    getValue: () => string;
    /** 条目 ID */
    id: string;
    /** 字段标签 */
    label: string;
    /** 设值（内部走 modeling.updateProperties） */
    setValue: (value: string) => void;
  }

  /** 文本输入条目（返回 Vue 函数组件） */
  export function TextFieldEntry(
    options: TextFieldEntryOptions,
  ): FunctionComponent;

  /** 条目是否被编辑过（用于面板「有未保存修改」提示） */
  export function isTextFieldEntryEdited(
    entry?: unknown,
    value?: unknown,
    previousValue?: unknown,
  ): boolean;
}

declare module 'bpmn-js-properties-panel' {
  /** 属性面板模块（注入 modeler additionalModules） */
  export const BpmnPropertiesPanelModule: Record<string, unknown>;
  /** 默认属性提供者模块（General/Documentation 等基础分组） */
  export const BpmnPropertiesProviderModule: Record<string, unknown>;

  /** 获取 diagram-js 注入的服务（modeling / translate / debounceInput 等） */
  export function useService<T = any>(serviceName: string): T;
}
