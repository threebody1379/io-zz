/**
 * 卡片式节点共享定义
 * @description 仿钉钉/飞书流程设计器视觉：节点渲染为带图标、标题、说明、徽章的白色卡片。
 * 渲染器（custom-renderer）、Palette、ContextPad 共用本模块的尺寸与图标定义。
 */

/** 卡片节点类型（对应 BPMN 元素） */
export type NodeCardKind = 'start' | 'approval' | 'copy' | 'condition' | 'end';

/** 卡片默认尺寸（bpmn-js 默认 100x80 过小，卡片式节点用统一规格；end 为紧凑规格） */
export const NODE_CARD_SIZES: Record<
  NodeCardKind,
  { height: number; width: number }
> = {
  start: { height: 64, width: 220 },
  approval: { height: 64, width: 220 },
  copy: { height: 64, width: 220 },
  condition: { height: 64, width: 220 },
  end: { height: 44, width: 140 },
};

/** 节点图标（lucide 风格线性图标，24 视口，currentColor 继承文字色） */
export const NODE_ICONS: Record<NodeCardKind, string> = {
  start:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="8" r="4"/><path d="M4 21v-1a8 8 0 0 1 8-8 8 8 0 0 1 8 8v1"/></svg>',
  approval:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="m16 11 2 2 4-4"/></svg>',
  copy:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m22 2-7 20-4-9-9-4Z"/><path d="M22 2 11 13"/></svg>',
  condition:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><line x1="6" y1="3" x2="6" y2="15"/><circle cx="18" cy="6" r="3"/><circle cx="6" cy="18" r="3"/><path d="M18 9a9 9 0 0 1-9 9"/></svg>',
  end: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="m9 12 2 2 4-4"/></svg>',
};

/** 节点中文名（Palette / ContextPad 标题） */
export const NODE_CARD_LABELS: Record<NodeCardKind, string> = {
  start: '发起人',
  approval: '审批人',
  copy: '抄送人',
  condition: '条件',
  end: '结束',
};

/** 卡片内容 */
export interface NodeCardContent {
  /** 徽章文本（如 分支数），不传则不渲染徽章 */
  badge?: string;
  /** 徽章色调：orange 条件类 / blue 默认 */
  badgeTone?: 'blue' | 'orange';
  /** 说明文本（第二行） */
  desc?: string;
  /** 标题（第一行） */
  title: string;
}

/** HTML 转义（用户输入拼入卡片前必须转义） */
export function escapeCardText(value: string): string {
  return value
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

/**
 * 生成卡片 HTML（注入 SVG foreignObject，需配合全局样式 .flow-node-card）
 */
export function cardHtml(kind: NodeCardKind, content: NodeCardContent): string {
  const { badge, badgeTone, desc, title } = content;
  return [
    '<div class="flow-node-card ',
    `flow-node-card--${kind}">`,
    `<span class="flow-node-card__icon">${NODE_ICONS[kind]}</span>`,
    '<span class="flow-node-card__body">',
    `<span class="flow-node-card__title">${escapeCardText(title)}</span>`,
    desc
      ? `<span class="flow-node-card__desc">${escapeCardText(desc)}</span>`
      : '',
    '</span>',
    badge
      ? `<span class="flow-node-card__badge${badgeTone ? ` is-${badgeTone}` : ''}">${escapeCardText(badge)}</span>`
      : '',
    '</div>',
  ].join('');
}
