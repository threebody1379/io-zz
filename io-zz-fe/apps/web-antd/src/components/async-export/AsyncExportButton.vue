<script setup lang="ts">
import { h, ref } from 'vue';
import { useRouter } from 'vue-router';

import { Button, message } from 'ant-design-vue';

/**
 * 异步导出按钮（公共组件）
 * @description 统一「提交后台导出任务 → 提示 → 去下载中心」的交互：
 * 导出接口只约定「提交即返回」（文件在后台生成，进度与下载统一在下载中心查看），
 * 组件负责防重复提交、统一成功文案以及下载中心跳转入口。
 *
 * 用法：`<AsyncExportButton :submit="() => exportXxxApi(params)" />`
 */
type ButtonSize = 'large' | 'middle' | 'small';
type ButtonType = 'dashed' | 'default' | 'link' | 'primary' | 'text';

interface AsyncExportButtonProps {
  /** 提交导出任务：调用后端异步导出接口，立即返回 */
  submit: () => Promise<unknown>;
  /** 按钮文案，默认「导出」 */
  text?: string;
  /** 按钮类型，同 a-button */
  type?: ButtonType;
  /** 按钮尺寸，同 a-button */
  size?: ButtonSize;
  /** 是否禁用（如无可导出的报表） */
  disabled?: boolean;
}

const props = withDefaults(defineProps<AsyncExportButtonProps>(), {
  text: '导出',
  type: 'default',
  size: 'middle',
  disabled: false,
});

/** 下载中心（DTS 任务列表）：导出完成后在此查看进度并下载 */
const DOWNLOAD_CENTER_PATH = '/system/infra/dts-task';

const router = useRouter();
const exporting = ref(false);

async function handleClick() {
  if (exporting.value || props.disabled) {
    return;
  }
  exporting.value = true;
  try {
    await props.submit();
    notifySubmitted();
  } catch {
    // 错误提示由请求层拦截器统一处理
  } finally {
    exporting.value = false;
  }
}

/** 成功提示：文案里直接给出下载中心入口，避免用户提交后找不到文件 */
function notifySubmitted() {
  message.success({
    content: h('span', [
      '导出任务已提交，请稍后到下载中心查看',
      h(
        Button,
        {
          class: 'ml-3',
          size: 'small',
          type: 'link',
          onClick: () => router.push(DOWNLOAD_CENTER_PATH),
        },
        () => '去下载中心',
      ),
    ]),
    duration: 6,
  });
}
</script>

<template>
  <Button
    :disabled="disabled"
    :loading="exporting"
    :size="size"
    :type="type"
    @click="handleClick"
  >
    <slot>{{ text }}</slot>
  </Button>
</template>
