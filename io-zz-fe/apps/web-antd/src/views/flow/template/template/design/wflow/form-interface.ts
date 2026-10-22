/**
 * 表单字段接口（供条件分支配置使用）
 * @description 上游 FormInterface.js 为 wflow 自研表单服务；本项目表单由 FcDesigner（form-create）维护，
 * 这里把 form-create 的 rule 数组拍平成设计器需要的字段列表 { id, key, name, type }
 * - key 作为条件表达式里的变量名
 * - type 决定可选比较符（见 utils/ConditionCompare.js 中 ProcessCondition.FORM）
 */
import type { Ref } from 'vue';

import { computed, ref } from 'vue';

/** 原始表单规则（form-create rule 数组） */
export const formJson: Ref<Record<string, any>[]> = ref([]);

/** 设计器识别的字段项 */
export interface WflowFormField {
  id: string;
  key: string;
  name: string;
  props: Record<string, any>;
  type: string;
}

/** form-create 组件类型 → 条件配置支持的字段类型（不支持的类型返回 null） */
const TYPE_MAP: Record<string, string> = {
  input: 'TextInput',
  inputNumber: 'NumberInput',
  number: 'NumberInput',
  textarea: 'TextInput',
};

/** 拍平规则数组（含子表单容器） */
function flatten(rules: Record<string, any>[], prefix = ''): WflowFormField[] {
  const fields: WflowFormField[] = [];
  for (const rule of rules) {
    if (!rule || rule.type === undefined) {
      continue;
    }
    if (Array.isArray(rule.children) && rule.children.length > 0) {
      fields.push(...flatten(rule.children, prefix));
      continue;
    }
    const mapped = TYPE_MAP[rule.type];
    if (!mapped || !rule.field) {
      continue;
    }
    fields.push({
      id: String(rule.field),
      key: String(rule.field),
      name: `${prefix}${rule.title ?? rule.field}`,
      props: { isContainer: false },
      type: mapped,
    });
  }
  return fields;
}

/** 拍平后的字段列表（条件配置据此渲染“表单字段”下拉） */
export const _formFields = computed(() => flatten(formJson.value));

/** 设置表单字段来源（传 form-create 的 rule 数组） */
export function setFormRules(rules?: Record<string, any>[]): void {
  formJson.value = Array.isArray(rules) ? rules : [];
}
