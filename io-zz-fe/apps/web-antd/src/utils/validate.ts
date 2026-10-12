import type { Rule } from 'ant-design-vue/es/form';

/**
 * 通用表单字段校验规则生成器（ant-design-vue Form，底层为 async-validator）。
 * 团队约定：页面内出现电话/邮箱等通用字段校验时，统一从这里取规则，
 * 不要在各页面重复维护正则，避免口径不一致。
 */

/** 大陆手机号：1 开头 + 第二位 3-9 + 9 位数字，允许 +86/- 前缀 */
const MOBILE_PATTERN = /^(\+?86-?)?1[3-9]\d{9}$/;

/** 校验规则的可选定制项 */
export interface FieldRuleOptions {
  /** 校验失败提示文案（默认见各规则） */
  message?: string;
  /** 触发时机（默认 blur） */
  trigger?: 'blur' | 'change' | ('blur' | 'change')[];
}

/**
 * 生成手机号校验规则
 * @example rules: { mobile: [createMobileRule()] }
 */
export function createMobileRule(options?: FieldRuleOptions): Rule {
  return {
    message: options?.message ?? '请输入正确的手机号码',
    pattern: MOBILE_PATTERN,
    trigger: options?.trigger ?? 'blur',
  };
}

/**
 * 生成邮箱校验规则（允许留空，填了则必须为合法邮箱）
 * @example rules: { email: [createEmailRule()] }
 */
export function createEmailRule(options?: FieldRuleOptions): Rule {
  return {
    message: options?.message ?? '请输入正确的邮箱地址',
    type: 'email',
    trigger: options?.trigger ?? 'blur',
  };
}
