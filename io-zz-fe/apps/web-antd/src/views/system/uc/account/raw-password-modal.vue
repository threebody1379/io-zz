<script setup lang="ts">
import { message } from 'ant-design-vue';

import { Button, Input, Modal } from 'ant-design-vue';

const props = defineProps<{
  /** 待展示的明文初始/重置密码 */
  password: string;
  /** 抽屉开关 */
  open: boolean;
}>();

const emit = defineEmits<{
  /** 关闭弹窗（v-model:open） */
  'update:open': [boolean];
}>();

/** 复制明文密码到剪贴板 */
async function copyPassword() {
  try {
    await navigator.clipboard.writeText(props.password);
    message.success('已复制到剪贴板');
  } catch {
    message.error('复制失败，请手动选择复制');
  }
}
</script>

<template>
  <Modal
    :open="open"
    ok-text="我知道了"
    title="初始密码"
    @cancel="emit('update:open', false)"
    @ok="emit('update:open', false)"
  >
    <p class="text-sm text-muted-foreground">
      用户初始/重置密码已生成，请妥善转交用户本人。关闭后将无法再次查看。
    </p>
    <div class="mt-3 flex items-center gap-2">
      <Input :value="password" readonly class="flex-1" />
      <Button type="primary" @click="copyPassword">复制</Button>
    </div>
  </Modal>
</template>
