<script setup lang="ts">
import type { ChatBlock, ChatMessage } from './useAgentChat';

import { IconifyIcon } from '@vben/icons';

import { Empty, Tag } from 'ant-design-vue';

import AgentChatBlock from './AgentChatBlock.vue';

/**
 * 对话消息列表（脚本消息区，智能体 / 凭证对话共用）
 * @description 助手消息按「块」渲染：文本 / 工具调用 / 工具返回 / 错误按流式发生的顺序展示。
 * finalOutput 为 false 的中间过程整段折叠为一块并默认收起，用户最终只看到最终输出。
 */
defineProps<{
  /** 会话消息列表 */
  messages: ChatMessage[];
}>();

/** 气泡样式：用户靠右主色，助手靠左描边 */
function bubbleClass(message: ChatMessage) {
  return message.role === 'user'
    ? 'rounded-lg rounded-tr-none bg-primary px-4 py-2 text-sm text-white'
    : 'rounded-lg rounded-tl-none border border-border bg-card px-4 py-2 text-sm';
}

/** 中间过程来源：优先输出键（链路环节），回退智能体编码 */
function processSource(block: Extract<ChatBlock, { kind: 'process' }>) {
  const { agent } = block;
  return (
    agent.outputKey || agent.outputAgentCode || agent.agentCode || '未知环节'
  );
}
</script>

<template>
  <Empty
    v-if="messages.length === 0"
    class="mt-20"
    description="输入问题开始对话"
  />
  <div v-else class="flex flex-col gap-4">
    <div
      v-for="message in messages"
      :key="message.id"
      :class="
        message.role === 'user' ? 'flex justify-end' : 'flex justify-start'
      "
    >
      <div class="max-w-[80%]">
        <div class="mb-1 text-xs text-muted-foreground">
          {{ message.role === 'user' ? '我' : '助手' }}
        </div>
        <div :class="bubbleClass(message)">
          <template v-for="(block, index) in message.blocks" :key="index">
            <!-- 中间过程（finalOutput = false）：整段折叠为一块，默认收起 -->
            <details
              v-if="block.kind === 'process'"
              class="process-block group my-1 rounded-md border border-dashed border-border bg-muted/40"
            >
              <summary
                class="flex cursor-pointer items-center gap-1.5 px-2 py-1.5 text-xs select-none"
              >
                <IconifyIcon
                  class="shrink-0 text-muted-foreground"
                  icon="lucide:git-branch"
                />
                <span class="shrink-0 font-medium text-muted-foreground">
                  中间过程
                </span>
                <Tag v-if="block.agent.type" class="shrink-0">
                  {{ block.agent.type }}
                </Tag>
                <span class="min-w-0 flex-1 truncate text-muted-foreground">
                  {{ processSource(block) }}
                </span>
                <span class="shrink-0 text-muted-foreground">
                  {{ block.blocks.length }} 段
                </span>
                <IconifyIcon
                  class="shrink-0 text-muted-foreground transition-transform group-open:rotate-180"
                  icon="lucide:chevron-down"
                />
              </summary>

              <div class="space-y-1 border-t border-border px-2 py-1.5">
                <AgentChatBlock
                  v-for="(sub, subIndex) in block.blocks"
                  :key="subIndex"
                  :block="sub"
                />
              </div>
            </details>

            <!-- 其余块：文本 / 工具调用 / 工具返回 / 附件 / 错误 -->
            <AgentChatBlock v-else :block="block" />
          </template>

          <!-- 流式光标 -->
          <span
            v-if="message.status === 'streaming'"
            class="ml-0.5 inline-block h-4 w-0.5 animate-pulse bg-primary align-middle"
          ></span>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
/* 去掉 <details> 默认三角标记，改用右侧 chevron 图标 */
.process-block > summary {
  list-style: none;
}

.process-block > summary::-webkit-details-marker {
  display: none;
}
</style>
