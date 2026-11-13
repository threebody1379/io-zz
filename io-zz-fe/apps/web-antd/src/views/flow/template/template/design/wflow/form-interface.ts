/**
 * 表单字段接口（供条件分支、办理人字段权限配置使用）
 * @description 上游 FormInterface.js 为 wflow 自研表单服务；本项目表单由 FcDesigner（form-create）维护，
 * 这里把 form-create 的 rule 数组拍平成设计器需要的字段列表 { id, key, name, type }
 * - key 作为条件表达式里的变量名
 * - type 决定可选比较符（见 utils/ConditionCompare.js 中 ProcessCondition.FORM）：
 *   文本 input/textarea → TextInput，数字 inputNumber/number/amount → NumberInput，
 *   单选 radio/select → SelectInput（候选项挂在 props.options）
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
  amount: 'NumberInput',
  input: 'TextInput',
  inputNumber: 'NumberInput',
  number: 'NumberInput',
  radio: 'SelectInput',
  select: 'SelectInput',
  textarea: 'TextInput',
};

/** 选项归一化：设计器 options 可能是 [{label,value}]、[{value}] 或字符串数组 */
function normalizeOptions(raw: unknown): Array<{ label: string; value: any }> {
  if (!Array.isArray(raw)) {
    return [];
  }
  return raw
    .filter((opt) => opt !== null && opt !== undefined)
    .map((opt: any) => {
      if (opt && typeof opt === 'object') {
        const value = opt.value ?? opt.label ?? opt.name;
        return { label: String(opt.label ?? opt.name ?? value ?? ''), value };
      }
      return { label: String(opt), value: opt };
    });
}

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
    // 单选/下拉的候选项随字段下发，条件值可直接下拉选择
    const options = normalizeOptions(rule.options ?? rule.props?.options);
    fields.push({
      id: String(rule.field),
      key: String(rule.field),
      name: `${prefix}${rule.title ?? rule.field}`,
      props: { isContainer: false, ...(options.length > 0 ? { options } : {}) },
      type: mapped,
    });
  }
  return fields;
}

/** 拍平后的字段列表（条件配置据此渲染“表单字段”下拉） */
export const _formFields = computed(() => flatten(formJson.value));

/**
 * 全部可绑定字段（不做类型过滤，含 checkbox / date / switch 等）
 * @description 供「办理人节点-表单字段权限」配置使用：字段权限对任意可绑定字段都适用
 */
export const _allFormFields = computed<WflowFormField[]>(() => {
  const fields: WflowFormField[] = [];
  const walk = (rules: Record<string, any>[], prefix: string) => {
    for (const rule of rules) {
      if (!rule || rule.type === undefined) {
        continue;
      }
      if (Array.isArray(rule.children) && rule.children.length > 0) {
        walk(rule.children, prefix);
        continue;
      }
      // 无 field 的条目（分割线等纯展示项）不参与字段权限
      if (!rule.field || rule.type === 'divider') {
        continue;
      }
      fields.push({
        id: String(rule.field),
        key: String(rule.field),
        name: `${prefix}${rule.title ?? rule.field}`,
        props: { isContainer: false },
        type: TYPE_MAP[rule.type] ?? String(rule.type),
      });
    }
  };
  walk(formJson.value, '');
  return fields;
});

/** 设置表单字段来源（传 form-create 的 rule 数组） */
export function setFormRules(rules?: Record<string, any>[]): void {
  formJson.value = Array.isArray(rules) ? rules : [];
}
