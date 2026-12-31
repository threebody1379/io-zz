<script setup lang="ts">
import type {
  ImAudioContent,
  ImFileContent,
  ImForwardMark,
  ImImageContent,
  ImLinkContent,
  ImLocationContent,
  ImMessageDTO,
  ImTextContent,
  ImVideoContent,
} from '#/api';

import { computed } from 'vue';

import { Image as AImage } from 'ant-design-vue';

import { imContentText } from '#/api';
import MapViewer from '#/components/map-picker/MapViewer.vue';
import { formatDateTime } from '#/utils/time';

type RichToken = { kind: 'emoji' | 'link' | 'text'; value: string };

const props = defineProps<{
  favorited?: boolean;
  group?: boolean;
  menuActive?: boolean;
  message: ImMessageDTO;
  mine: boolean;
  online?: boolean;
  pinned?: boolean;
  selectable?: boolean;
  selected?: boolean;
  /** 审计等只读场景传 false，避免展示未装配的已读回执 */
  showReadStatus?: boolean;
  showTime?: boolean;
}>();

const emit = defineEmits<{
  avatarClick: [senderId: number];
  contextmenu: [payload: { event: MouseEvent; message: ImMessageDTO }];
  select: [message: ImMessageDTO];
}>();

const EMOJI: Record<string, string> = {
  微笑: '😄',
  大笑: '😂',
  难过: '😔',
  哭: '😭',
  惊讶: '😮',
  思考: '🤔',
  赞: '👍',
  OK: '👌',
  鼓掌: '👏',
  爱心: '❤️',
};

const TOKEN_RE = new RegExp(`\\[(${Object.keys(EMOJI).join('|')})\\]|https?:\\/\\/[^\\s]+`, 'g');
const AVATAR_COLORS = [
  '#5b6bf5',
  '#18a58b',
  '#e0782a',
  '#c2558b',
  '#3f8fd0',
  '#7a5bd0',
];

const messageType = computed(() => props.message.messageType ?? 'TEXT');
const fileContent = computed(() => (props.message.content ?? {}) as ImFileContent);
const imageContent = computed(() => (props.message.content ?? {}) as ImImageContent);
const audioContent = computed(() => (props.message.content ?? {}) as ImAudioContent);
const videoContent = computed(() => (props.message.content ?? {}) as ImVideoContent);
const linkContent = computed(() => (props.message.content ?? {}) as ImLinkContent);
const locationContent = computed(() => (props.message.content ?? {}) as ImLocationContent);
const textContent = computed(() => (props.message.content ?? {}) as ImTextContent);
const isTip = computed(() => messageType.value === 'RECALL' || messageType.value === 'SYSTEM');
const tipText = computed(() => imContentText(props.message) || '系统提示');
const imageSrc = computed(() =>
  String(imageContent.value.previewUrl || imageContent.value.url || ''),
);
const forwardFrom = computed(() =>
  (props.message.content as ImForwardMark | undefined)?.forwardFrom,
);
const avatarText = computed(() => {
  const name = String(props.message.senderName || props.message.senderId || '?').trim();
  return name.slice(0, 1).toUpperCase();
});
const avatarColor = computed(() => {
  const id = Number(props.message.senderId ?? 0);
  return AVATAR_COLORS[Math.abs(id) % AVATAR_COLORS.length];
});

function handleAvatarClick() {
  if (props.message.senderId) {
    emit('avatarClick', Number(props.message.senderId));
  }
}

function parseRichText(content?: string): RichToken[] {
  const text = content ?? '';
  const tokens: RichToken[] = [];
  let last = 0;
  for (const match of text.matchAll(TOKEN_RE)) {
    const start = match.index ?? 0;
    if (start > last) {
      tokens.push({ kind: 'text', value: text.slice(last, start) });
    }
    const value = match[0];
    const emojiName = match[1];
    const emoji = emojiName ? EMOJI[emojiName] : undefined;
    if (emoji) {
      tokens.push({ kind: 'emoji', value: emoji });
    } else {
      tokens.push({ kind: 'link', value: value.replace(/[),.,，。！？]+$/, '') });
    }
    last = start + value.length;
  }
  if (last < text.length) {
    tokens.push({ kind: 'text', value: text.slice(last) });
  }
  return tokens;
}

const richTokens = computed(() => parseRichText(textContent.value.text));

function formatFileSize(size?: number) {
  if (!size || size <= 0) {
    return '';
  }
  if (size < 1024) {
    return `${size} B`;
  }
  if (size < 1024 * 1024) {
    return `${(size / 1024).toFixed(1)} KB`;
  }
  return `${(size / 1024 / 1024).toFixed(1)} MB`;
}

function linkHost(url?: string) {
  if (!url) {
    return '';
  }
  try {
    return new URL(url).host;
  } catch {
    return url;
  }
}

</script>

<template>
  <div v-if="isTip" class="my-4 flex justify-center">
    <span class="rounded-full bg-muted px-3 py-1 text-xs text-text-tertiary">{{ tipText }}</span>
  </div>

  <div
    v-else
    class="group flex gap-2"
    :class="[mine ? 'flex-row-reverse' : '', menuActive ? 'rounded-lg bg-primary/5' : '']"
    :data-message-id="message.id"
    @contextmenu.prevent="emit('contextmenu', { event: $event, message })"
  >
    <label v-if="selectable" class="flex shrink-0 cursor-pointer items-center" @click.stop>
      <input
        type="checkbox"
        class="size-4 accent-primary"
        :checked="selected"
        @change="emit('select', message)"
      />
    </label>
    <div
      class="relative mt-1 flex size-9 shrink-0 cursor-pointer items-center justify-center rounded-full text-sm font-medium text-white ring-offset-2 ring-offset-card hover:ring-2 hover:ring-primary"
      :style="{ backgroundColor: avatarColor }"
      title="查看账号资料"
      @click="handleAvatarClick"
    >
      {{ avatarText }}
      <span
        v-if="online"
        class="absolute bottom-0 right-0 size-2.5 rounded-full bg-green-500 ring-2 ring-card"
        title="在线"
      ></span>
    </div>

    <div
      class="flex min-w-0 max-w-[min(78%,640px)] flex-col"
      :class="mine ? 'items-end' : 'items-start'"
    >
      <div v-if="showTime" class="mb-1 text-[11px] text-text-tertiary">
        {{ formatDateTime(message.sendTime || '') }}
      </div>
      <div v-if="group && !mine" class="mb-1 text-xs text-text-tertiary">
        {{ message.senderName || message.senderId }}
      </div>

      <div
        class="relative min-w-0 rounded-xl px-3 py-2 text-sm leading-relaxed shadow-sm"
        :class="[
          mine ? 'bg-primary text-white' : 'border border-border bg-card text-foreground',
          menuActive ? 'ring-2 ring-primary' : '',
        ]"
      >
        <span
          v-if="favorited || pinned"
          class="absolute -top-2 right-2 flex gap-0.5 rounded-full bg-card px-1.5 text-[10px] shadow-sm"
          :class="mine ? 'text-primary' : 'text-text-tertiary'"
        >
          <span v-if="pinned" title="已置顶">📌</span>
          <span v-if="favorited" title="已收藏">★</span>
        </span>
        <div
          v-if="message.quote"
          class="mb-1.5 border-l-2 px-2 py-1 text-xs opacity-75"
          :class="mine ? 'border-white/70' : 'border-primary'"
        >
          <div class="font-medium">{{ message.quote.senderName || '未知' }}</div>
          <div class="line-clamp-2 break-words">{{ message.quote.summary || '消息' }}</div>
        </div>
        <div v-if="forwardFrom" class="mb-1 text-xs opacity-70">转发自 {{ forwardFrom }}</div>
        <div v-if="messageType === 'TEXT'" class="whitespace-pre-wrap break-words">
          <template v-for="(token, index) in richTokens" :key="index">
            <span v-if="token.kind === 'text'">{{ token.value }}</span>
            <span v-else-if="token.kind === 'emoji'" class="mx-0.5 inline-block text-base">{{
              token.value
            }}</span>
            <a
              v-else
              :href="token.value"
              target="_blank"
              rel="noreferrer"
              class="underline decoration-dotted"
              :class="mine ? 'text-white' : 'text-primary'"
              >{{ token.value }}</a>
          </template>
        </div>

        <div v-else-if="messageType === 'IMAGE'" class="flex justify-center">
          <AImage
            v-if="imageSrc"
            :src="imageSrc"
            class="max-h-60 max-w-[320px] rounded-lg object-cover"
          />
          <span v-else class="text-xs text-text-tertiary">图片已失效</span>
        </div>

        <div v-else-if="messageType === 'FILE'" class="flex min-w-[220px] items-center gap-2">
          <span class="text-2xl">📄</span>
          <div class="min-w-0 flex-1">
            <div class="truncate font-medium">{{ fileContent.fileName || '文件' }}</div>
            <div class="text-xs opacity-70">{{ formatFileSize(fileContent.fileSize) }}</div>
          </div>
        </div>

        <div v-else-if="messageType === 'AUDIO'" class="flex items-center gap-2">
          <audio
            v-if="audioContent.url"
            controls
            preload="none"
            :src="String(audioContent.url)"
            class="h-8 w-56 max-w-full"
          ></audio>
          <span v-if="audioContent.duration" class="shrink-0 text-xs opacity-70">
            {{ audioContent.duration }}″
          </span>
        </div>

        <div v-else-if="messageType === 'VIDEO'">
          <video
            v-if="videoContent.url"
            controls
            preload="metadata"
            :src="String(videoContent.url)"
            :poster="videoContent.previewUrl ? String(videoContent.previewUrl) : undefined"
            class="max-h-64 max-w-[360px] rounded-lg"
          ></video>
          <span v-else class="text-xs text-text-tertiary">视频已失效</span>
        </div>

        <a
          v-else-if="messageType === 'LINK'"
          :href="String(linkContent.url || '')"
          target="_blank"
          rel="noreferrer"
          class="block min-w-[220px] max-w-[320px] rounded-lg border p-2"
          :class="mine ? 'border-white/30 bg-white/10' : 'border-border bg-card'"
        >
          <div class="truncate font-medium">{{ linkContent.title || linkContent.url || '链接' }}</div>
          <div class="mt-1 truncate text-xs opacity-70">
            {{ linkContent.description || linkHost(String(linkContent.url || '')) }}
          </div>
          <div class="mt-1 text-xs text-primary">打开链接 →</div>
        </a>

        <div v-else-if="messageType === 'LOCATION'" class="w-[280px] max-w-full">
          <MapViewer
            :address="locationContent.address"
            :latitude="locationContent.lat"
            :longitude="locationContent.lng"
            :height="160"
          />
        </div>

        <div v-else class="whitespace-pre-wrap break-words">
          {{ imContentText(message) || '暂不支持的消息类型' }}
        </div>
      </div>

      <div class="mt-1 flex items-center gap-3 text-xs">
        <span
          v-if="mine && message.id && showReadStatus !== false"
          class="flex items-center gap-1"
          :class="(message.readCount ?? 0) > 0 ? 'text-primary' : 'text-text-tertiary'"
        >
          <template v-if="group">
            已读 {{ message.readCount ?? 0 }}
            <template v-if="(message.unreadCount ?? 0) > 0"> · 未读 {{ message.unreadCount }}</template>
          </template>
          <template v-else>{{ (message.readCount ?? 0) > 0 ? '已读' : '未读' }}</template>
        </span>
      </div>
    </div>
  </div>
</template>
