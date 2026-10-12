/**
 * Flow（工作流）类型配置的数据契约与转换工具
 * @description 与后端 FlowConfig 对齐：branches(List<Branch>) + defaultAgentCode +
 * credentialCode / modelCode（LLM 语义分支用）+ instruction。
 * Branch：agentCode（路由键/容器兜底）+ matcher（命中方式）+ matcher 专属条件 + children（嵌套）。
 * 本文件集中维护表单模型、匹配器元信息、前后端结构转换与校验，供 upsert / detail / 可视化组件复用。
 */

export type MatcherType = 'KEYWORD' | 'EXPRESSION' | 'LLM';

/** 表单态分支（含 __id 仅用于 v-for 稳定 key，序列化时剔除） */
export interface BranchFormItem {
  __id: string;
  agentCode: string;
  matcher: MatcherType;
  keywords: string[];
  expression: string;
  capability: string;
  children: BranchFormItem[];
}

/** 匹配器元信息：标签 / 说明 / 图标 / 色相（用于编辑器与可视化的配色） */
export const MATCHER_META: Record<
  MatcherType,
  { desc: string; hue: number; icon: string; label: string; short: string }
> = {
  KEYWORD: {
    label: '关键字匹配',
    short: '关键字',
    desc: '输入（忽略大小写）包含任一关键字即命中',
    icon: 'lucide:text-search',
    hue: 152,
  },
  EXPRESSION: {
    label: '表达式匹配',
    short: '表达式',
    desc: '用 Spring EL 求值 expression，结果为 true 即命中（可用变量 input）',
    icon: 'lucide:code-2',
    hue: 265,
  },
  LLM: {
    label: 'LLM 语义匹配',
    short: 'LLM',
    desc: '由模型按能力描述选出最匹配的分支（需配置凭证/模型）',
    icon: 'lucide:sparkles',
    hue: 32,
  },
};

/** 匹配器下拉选项 */
export const MATCHER_OPTIONS = (
  Object.keys(MATCHER_META) as MatcherType[]
).map((value) => ({ label: MATCHER_META[value].label, value }));

let _seq = 0;
function genBranchId(): string {
  _seq += 1;
  return `b_${Date.now().toString(36)}_${_seq}`;
}

/** 新建一个空分支（默认 KEYWORD 匹配器） */
export function createEmptyBranch(): BranchFormItem {
  return {
    __id: genBranchId(),
    agentCode: '',
    matcher: 'KEYWORD',
    keywords: [],
    expression: '',
    capability: '',
    children: [],
  };
}

/** 后端 Branch → 表单 BranchFormItem（matcher 缺省按 KEYWORD 兼容历史配置） */
export function normalizeBranch(raw: Record<string, unknown>): BranchFormItem {
  const matcher = (raw.matcher as MatcherType) ?? 'KEYWORD';
  const keywordsRaw = raw.keywords;
  const keywords = Array.isArray(keywordsRaw)
    ? (keywordsRaw.filter((k) => typeof k === 'string') as string[])
    : [];
  const childrenRaw = raw.children;
  const children = Array.isArray(childrenRaw)
    ? (childrenRaw as Record<string, unknown>[]).map((c) => normalizeBranch(c))
    : [];
  return {
    __id: genBranchId(),
    agentCode: (raw.agentCode as string) ?? '',
    matcher,
    keywords,
    expression: (raw.expression as string) ?? '',
    capability: (raw.capability as string) ?? '',
    children,
  };
}

/** 后端 branches → 表单模型 */
export function normalizeBranches(
  raw: unknown,
): BranchFormItem[] {
  if (!Array.isArray(raw)) {
    return [];
  }
  return (raw as Record<string, unknown>[]).map((item) => normalizeBranch(item));
}

/** 表单 BranchFormItem → 后端 Branch（剔除 __id 与空匹配字段，空子分支不落库） */
export function toBranchConfig(item: BranchFormItem): Record<string, unknown> {
  const branch: Record<string, unknown> = { agentCode: item.agentCode };
  branch.matcher = item.matcher;
  if (item.matcher === 'KEYWORD') {
    const keywords = item.keywords.map((k) => k.trim()).filter(Boolean);
    if (keywords.length) {
      branch.keywords = keywords;
    }
  } else if (item.matcher === 'EXPRESSION') {
    const expression = item.expression.trim();
    if (expression) {
      branch.expression = expression;
    }
  } else if (item.matcher === 'LLM') {
    const capability = item.capability.trim();
    if (capability) {
      branch.capability = capability;
    }
  }
  const children = item.children
    .map((c) => toBranchConfig(c))
    .filter(
      (c) =>
        Boolean(c.agentCode) ||
        Boolean(c.keywords) ||
        Boolean(c.expression) ||
        Boolean(c.capability) ||
        Boolean(c.children),
    );
  if (children.length) {
    branch.children = children;
  }
  return branch;
}

/** 任一分支（含嵌套子分支）是否使用 LLM 语义匹配器 */
export function hasLlmMatcher(branches: BranchFormItem[]): boolean {
  return branches.some(
    (b) =>
      b.matcher === 'LLM' ||
      (b.children.length > 0 && hasLlmMatcher(b.children)),
  );
}

/** 校验单个分支，返回错误信息数组（不抛异常，便于汇总与内联展示） */
export function validateBranch(item: BranchFormItem): string[] {
  const errors: string[] = [];
  if (!item.agentCode) {
    errors.push('请选择目标智能体');
  }
  if (item.matcher === 'KEYWORD') {
    if (!item.keywords.some((k) => k.trim())) {
      errors.push('请至少填写一个命中关键字');
    }
  } else if (item.matcher === 'EXPRESSION') {
    if (!item.expression.trim()) {
      errors.push('请填写匹配表达式');
    }
  }
  for (const child of item.children) {
    errors.push(...validateBranch(child).map((e) => `子分支：${e}`));
  }
  return errors;
}

/** 校验整棵分支树，返回首个可读错误（用于表单级校验提示）；无错误返回 null */
export function firstBranchError(branches: BranchFormItem[]): string | null {
  for (const b of branches) {
    const errs = validateBranch(b);
    if (errs.length) {
      return errs[0];
    }
  }
  return null;
}
