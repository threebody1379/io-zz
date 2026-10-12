<script setup lang="ts">
import { computed } from 'vue';

import { message } from 'ant-design-vue';

import { Button, Input, Modal } from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  /** 邀请码 */
  invitationCode?: string;
  /** 过期时间（LocalDateTime，ISO 字符串） */
  expireTime?: string;
  /** 邀请短链（注册地址） */
  shortUrl?: string;
  /** 短链过期时间（LocalDateTime，ISO 字符串，可能为 null 表示长期有效） */
  shortUrlExpireTime?: string | null;
  /** 弹窗开关 */
  open: boolean;
}>();

const emit = defineEmits<{
  /** 关闭弹窗（v-model:open） */
  'update:open': [boolean];
}>();

/** 邀请码有效期展示：优先格式化，失败回退原值 */
const expireText = computed(() =>
  props.expireTime ? formatDateTime(props.expireTime) || props.expireTime : '-',
);

/** 短链有效期展示：null 视为长期有效 */
const shortUrlExpireText = computed(() =>
  props.shortUrlExpireTime
    ? formatDateTime(props.shortUrlExpireTime) || props.shortUrlExpireTime
    : '长期有效',
);

/** 复制文本到剪贴板 */
async function copy(text: string, successMsg: string) {
  if (!text) {
    return;
  }
  try {
    await navigator.clipboard.writeText(text);
    message.success(successMsg);
  } catch {
    message.error('复制失败，请手动选择复制');
  }
}
</script>

<template>
  <Modal
    :open="open"
    ok-text="我知道了"
    title="邀请注册"
    @cancel="emit('update:open', false)"
    @ok="emit('update:open', false)"
  >
    <p class="text-sm text-muted-foreground">
      邀请注册信息已生成，请通过邀请码或邀请链接完成注册。关闭后将无法再次查看，请妥善保存。
    </p>
    <div class="mt-3">
      <div class="mb-1.5 text-xs text-muted-foreground">邀请码</div>
      <div class="flex items-center gap-2">
        <Input
          :value="invitationCode"
          readonly
          class="flex-1"
          placeholder="未获取到邀请码"
        />
        <Button
          :disabled="!invitationCode"
          type="primary"
          @click="copy(invitationCode, '邀请码已复制到剪贴板')"
        >
          复制
        </Button>
      </div>
    </div>
    <div class="mt-3">
      <div class="mb-1.5 text-xs text-muted-foreground">邀请链接</div>
      <div class="flex items-center gap-2">
        <Input
          :value="shortUrl"
          readonly
          class="flex-1"
          placeholder="未获取到邀请链接"
        />
        <Button
          :disabled="!shortUrl"
          type="primary"
          @click="copy(shortUrl, '邀请链接已复制到剪贴板')"
        >
          复制
        </Button>
      </div>
    </div>
    <div class="mt-3 flex flex-wrap gap-x-6 gap-y-1 text-sm text-muted-foreground">
      <span>邀请码有效期至：{{ expireText }}</span>
      <span>链接有效期至：{{ shortUrlExpireText }}</span>
    </div>
  </Modal>
</template>
