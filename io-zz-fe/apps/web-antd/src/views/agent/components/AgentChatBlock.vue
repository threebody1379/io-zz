<script setup lang="ts">
import type { ChatBlock } from './useAgentChat';
import type { ChatRagDocumentRef } from '#/api';

import { IconifyIcon } from '@vben/icons';

import { Tag } from 'ant-design-vue';

/**
 * 单条内容块渲染（文本 / 工具调用 / 工具返回 / 附件 / 知识库引用 / 错误）
 * @description 供 AgentChatMessages 的顶层与「中间过程」折叠块内部复用；
 * 中间过程块（process）本身由 AgentChatMessages 折叠展示，不在此处理。
 */
defineProps<{
  /** 内容块 */
  block: ChatBlock;
}>();

/**
 * 是否按普通文本渲染
 * @description mimeType 缺省或 text/* 走文本；其余（application/json 等）走等宽源码块
 */
function isPlainText(mimeType?: string) {
  return !mimeType || mimeType.startsWith('text/');
}

/** 工具块折叠态摘要：取返回 / 入参 / 明细，压缩空白后截断，便于一眼看出调用了什么 */
function toolSummary(block: Extract<ChatBlock, { kind: 'tool' }>) {
  const source = (block.result || block.args || block.detail || '')
    .replaceAll(/\s+/g, ' ')
    .trim();
  return source.length > 60 ? `${source.slice(0, 60)}…` : source;
}

/** 知识库引用块的折叠态摘要：知识库名 + 命中文档数 */
function referenceSummary(block: Extract<ChatBlock, { kind: 'reference' }>) {
  return block.references
    .map((item) => {
      const name = item.knowledgeName ?? `知识库 #${item.knowledgeId ?? '-'}`;
      return `${name}（${item.documents?.length ?? 0}）`;
    })
    .join('、');
}

/** 知识库展示名：缺失标题时回退知识库 ID */
function knowledgeLabel(item: { knowledgeId?: number; knowledgeName?: string }) {
  return item.knowledgeName ?? `知识库 #${item.knowledgeId ?? '-'}`;
}

/** 文档展示名：缺失标题时回退文档 ID */
function documentLabel(doc: ChatRagDocumentRef) {
  return doc.title ?? `文档 #${doc.documentId ?? '-'}`;
}

/** 命中得分（保留 3 位），缺失时不展示 */
function documentScore(doc: ChatRagDocumentRef) {
  return typeof doc.score === 'number' ? doc.score.toFixed(3) : '';
}
</script>

<template>
  <!-- 文本（非 text/* 按源码块展示） -->
  <div v-if="block.kind === 'text'" class="my-1 first:mt-0 last:mb-0">
    <span
      v-if="isPlainText(block.mimeType)"
      class="break-words whitespace-pre-wrap"
      >{{ block.text }}</span
    >
    <pre
      v-else
      class="max-h-48 overflow-auto text-xs break-all whitespace-pre-wrap text-muted-foreground"
      >{{ block.text }}</pre>
  </div>

  <!-- 工具调用 / 工具返回：默认折叠，展开查看入参与返回明细 -->
  <details
    v-else-if="block.kind === 'tool'"
    class="tool-block group my-1 rounded-md border border-dashed border-border"
  >
    <summary
      class="flex cursor-pointer items-center gap-1.5 px-2 py-1.5 text-xs select-none"
    >
      <Tag :color="block.phase === 'call' ? 'processing' : 'success'">
        {{ block.phase === 'call' ? '工具调用' : '工具返回' }}
      </Tag>
      <span class="shrink-0 font-medium">{{ block.name || '工具' }}</span>
      <span class="min-w-0 flex-1 truncate text-muted-foreground">{{
        toolSummary(block)
      }}</span>
      <IconifyIcon
        class="shrink-0 text-muted-foreground transition-transform group-open:rotate-180"
        icon="lucide:chevron-down"
      />
    </summary>

    <div class="space-y-2 border-t border-border px-2 py-2">
      <div v-if="block.args">
        <div class="mb-1 text-xs text-muted-foreground">入参</div>
        <pre
          class="max-h-48 overflow-auto rounded bg-accent/40 p-2 text-xs break-all whitespace-pre-wrap"
          >{{ block.args }}</pre>
      </div>

      <div v-if="block.result">
        <div class="mb-1 text-xs text-muted-foreground">返回</div>
        <pre
          class="max-h-48 overflow-auto rounded bg-accent/40 p-2 text-xs break-all whitespace-pre-wrap"
          >{{ block.result }}</pre>
      </div>

      <pre
        v-if="!block.args && !block.result"
        class="max-h-48 overflow-auto rounded bg-accent/40 p-2 text-xs break-all whitespace-pre-wrap text-muted-foreground"
        >{{ block.detail || '-' }}</pre>
    </div>
  </details>

  <!-- 附件（历史会话消息 parts：图片直接预览，其余按链接展示） -->
  <div v-else-if="block.kind === 'file'" class="my-1">
    <a
      v-if="block.part.url"
      :href="block.part.url"
      rel="noopener noreferrer"
      target="_blank"
    >
      <img
        v-if="block.part.type === 'IMAGE'"
        :alt="block.part.name ?? '附件'"
        class="max-h-48 rounded-md border border-border"
        :src="block.part.url"
      />
      <span v-else class="text-xs underline">
        [{{ block.part.type ?? '附件' }}]
        {{ block.part.name ?? block.part.url }}
      </span>
    </a>
    <span v-else class="text-xs text-muted-foreground">
      [{{ block.part.type ?? '附件' }}] {{ block.part.name ?? '-' }}
    </span>
  </div>

  <!-- 知识库引用：本轮回答命中了哪些知识库 / 文档，默认折叠 -->
  <details
    v-else-if="block.kind === 'reference'"
    class="ref-block group my-1 rounded-md border border-dashed border-border"
  >
    <summary
      class="flex cursor-pointer items-center gap-1.5 px-2 py-1.5 text-xs select-none"
    >
      <IconifyIcon
        class="shrink-0 text-muted-foreground"
        icon="lucide:book-open"
      />
      <span class="shrink-0 font-medium text-muted-foreground">
        知识库引用
      </span>
      <span class="min-w-0 flex-1 truncate text-muted-foreground">
        {{ referenceSummary(block) }}
      </span>
      <IconifyIcon
        class="shrink-0 text-muted-foreground transition-transform group-open:rotate-180"
        icon="lucide:chevron-down"
      />
    </summary>

    <div class="space-y-2 border-t border-border px-2 py-2">
      <div
        v-for="(reference, refIndex) in block.references"
        :key="refIndex"
        class="text-xs"
      >
        <div class="mb-1 font-medium">{{ knowledgeLabel(reference) }}</div>
        <div
          v-for="(doc, docIndex) in reference.documents ?? []"
          :key="docIndex"
          class="flex items-center gap-1.5 py-0.5"
        >
          <span class="min-w-0 flex-1 truncate" :title="documentLabel(doc)">
            {{ documentLabel(doc) }}
          </span>
          <Tag v-if="doc.collectionName" class="shrink-0">
            {{ doc.collectionName }}
          </Tag>
          <span
            v-if="doc.hitCount !== undefined"
            class="shrink-0 text-muted-foreground"
          >
            {{ doc.hitCount }} 段
          </span>
          <span class="shrink-0 text-muted-foreground">
            {{ documentScore(doc) }}
          </span>
        </div>
      </div>
    </div>
  </details>

  <!-- 错误 -->
  <div v-else-if="block.kind === 'error'" class="my-1 text-xs text-red-500">
    {{ block.message }}
  </div>
</template>

<style scoped>
/* 去掉 <details> 默认三角标记，改用右侧 chevron 图标 */
.tool-block > summary,
.ref-block > summary {
  list-style: none;
}

.tool-block > summary::-webkit-details-marker,
.ref-block > summary::-webkit-details-marker {
  display: none;
}
</style>
