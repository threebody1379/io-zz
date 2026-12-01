<script setup lang="ts">
import type { ImLinkContent, ImLocationContent } from '#/api';
import type { MapPoint } from '#/components/map-picker/MapPicker.vue';

import { ref } from 'vue';

import {
  Input as AInput,
  Button,
  message,
  Modal,
  Popover,
} from 'ant-design-vue';

import MapPicker from '#/components/map-picker/MapPicker.vue';

type AttachmentType = 'AUDIO' | 'FILE' | 'IMAGE' | 'VIDEO';

defineProps<{
  busy?: boolean;
  disabled?: boolean;
}>();

const emit = defineEmits<{
  attachment: [payload: { file: File; type: AttachmentType }];
  link: [payload: ImLinkContent];
  location: [payload: ImLocationContent];
  text: [content: string];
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

const text = ref('');
const emojiOpen = ref(false);
const linkOpen = ref(false);
const locationOpen = ref(false);
const linkUrl = ref('');
const linkTitle = ref('');
const linkDescription = ref('');
const locationPoint = ref<MapPoint>({});
const imageInput = ref<HTMLInputElement>();
const fileInput = ref<HTMLInputElement>();
const audioInput = ref<HTMLInputElement>();
const videoInput = ref<HTMLInputElement>();

function submit() {
  const value = text.value.trim();
  if (!value) {
    return;
  }
  emit('text', value);
  text.value = '';
}

function handleKeydown(event: KeyboardEvent) {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault();
    submit();
  }
}

function appendEmoji(emoji: string) {
  text.value += `[${emoji}]`;
  emojiOpen.value = false;
}

function pickFile(type: AttachmentType) {
  const input = {
    IMAGE: imageInput,
    FILE: fileInput,
    AUDIO: audioInput,
    VIDEO: videoInput,
  }[type];
  input.value?.click();
}

function handleFileChange(event: Event, type: AttachmentType) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = '';
  if (file) {
    emit('attachment', { file, type });
  }
}

function submitLink() {
  const url = linkUrl.value.trim();
  if (!/^https?:\/\//i.test(url)) {
    message.warning('请输入 http(s) 链接');
    return;
  }
  emit('link', {
    url,
    title: linkTitle.value.trim() || url,
    description: linkDescription.value.trim(),
  });
  linkOpen.value = false;
  linkUrl.value = '';
  linkTitle.value = '';
  linkDescription.value = '';
}

function submitLocation() {
  const lat = locationPoint.value.latitude;
  const lng = locationPoint.value.longitude;
  if (lat == null || lng == null || lat < -90 || lat > 90 || lng < -180 || lng > 180) {
    message.warning('请在地图上选择位置');
    return;
  }
  emit('location', {
    lat,
    lng,
    address: locationPoint.value.poiName || locationPoint.value.address,
  });
  locationOpen.value = false;
  locationPoint.value = {};
}
</script>

<template>
  <div class="border-t border-border bg-card px-4 py-3">
    <div class="mb-2 flex items-center gap-1">
      <Popover v-model:open="emojiOpen" trigger="click" placement="topLeft">
        <button type="button" title="表情" class="rounded px-2 py-1 text-base hover:bg-muted">☺</button>
        <template #content>
          <div class="grid w-56 grid-cols-5 gap-1">
            <button
              v-for="(emoji, name) in EMOJI"
              :key="name"
              type="button"
              :title="name"
              class="rounded p-1 text-lg hover:bg-muted"
              @click="appendEmoji(name)"
            >
              {{ emoji }}
            </button>
          </div>
        </template>
      </Popover>
      <button
        type="button"
        title="图片"
        class="rounded px-2 py-1 text-base hover:bg-muted"
        @click="pickFile('IMAGE')"
      >
        🖼
      </button>
      <button
        type="button"
        title="文件"
        class="rounded px-2 py-1 text-base hover:bg-muted"
        @click="pickFile('FILE')"
      >
        📎
      </button>
      <button
        type="button"
        title="语音"
        class="rounded px-2 py-1 text-base hover:bg-muted"
        @click="pickFile('AUDIO')"
      >
        🎙
      </button>
      <button
        type="button"
        title="视频"
        class="rounded px-2 py-1 text-base hover:bg-muted"
        @click="pickFile('VIDEO')"
      >
        🎬
      </button>
      <button
        type="button"
        title="链接"
        class="rounded px-2 py-1 text-base hover:bg-muted"
        @click="linkOpen = true"
      >
        🔗
      </button>
      <button
        type="button"
        title="位置"
        class="rounded px-2 py-1 text-base hover:bg-muted"
        @click="locationOpen = true"
      >
        📍
      </button>
      <span class="ml-auto text-xs text-text-tertiary">Enter 发送 · Shift+Enter 换行</span>
    </div>

    <div class="flex items-end gap-2">
      <AInput.TextArea
        v-model:value="text"
        :rows="3"
        :disabled="disabled || busy"
        placeholder="输入消息，支持 [微笑] 表情占位符；可粘贴链接"
        class="flex-1 resize-none"
        @keydown="handleKeydown"
      />
      <Button type="primary" :disabled="disabled" :loading="busy" @click="submit">发送</Button>
    </div>

    <input ref="imageInput" type="file" accept="image/*" class="hidden" @change="handleFileChange($event, 'IMAGE')" />
    <input ref="fileInput" type="file" class="hidden" @change="handleFileChange($event, 'FILE')" />
    <input ref="audioInput" type="file" accept="audio/*" class="hidden" @change="handleFileChange($event, 'AUDIO')" />
    <input ref="videoInput" type="file" accept="video/*" class="hidden" @change="handleFileChange($event, 'VIDEO')" />

    <Modal v-model:open="linkOpen" title="发送链接" @ok="submitLink">
      <div class="space-y-3">
        <AInput v-model:value="linkUrl" placeholder="https://example.com" />
        <AInput v-model:value="linkTitle" placeholder="标题（可选）" />
        <AInput v-model:value="linkDescription" placeholder="描述（可选）" />
      </div>
    </Modal>

    <Modal
      v-model:open="locationOpen"
      :width="900"
      title="发送位置"
      @ok="submitLocation"
    >
      <MapPicker v-model="locationPoint" :height="420" />
    </Modal>
  </div>
</template>
