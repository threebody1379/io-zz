<script lang="ts" setup>
import type { AuthApi } from '#/api';

import { computed, onBeforeUnmount, ref } from 'vue';

import { $t } from '@vben/locales';

import { message } from 'ant-design-vue';

import { sendEmailCaptchaApi } from '#/api';

defineProps<{ loading?: boolean }>();

const emit = defineEmits<{
  back: [];
  submit: [params: AuthApi.EmailLoginParams];
}>();

/** 邮箱格式校验（仅做基本格式判断，真实有效性由服务端发送结果校验） */
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

/** 验证码重发倒计时（秒），0 表示可发送 */
const COUNTDOWN_SECONDS = 60;

const email = ref('');
const code = ref('');
const sending = ref(false);
const countdown = ref(0);

/** 倒计时定时器 */
let timer: ReturnType<typeof setInterval> | undefined;

const sendButtonText = computed(() =>
  countdown.value > 0 ? `${countdown.value}s 后重发` : '发送验证码',
);

const canSubmit = computed(
  () => EMAIL_PATTERN.test(email.value.trim()) && code.value.trim().length > 0,
);

/** 开始重发倒计时 */
function startCountdown() {
  countdown.value = COUNTDOWN_SECONDS;
  timer = setInterval(() => {
    countdown.value -= 1;
    if (countdown.value <= 0) {
      stopCountdown();
    }
  }, 1000);
}

function stopCountdown() {
  if (timer) {
    clearInterval(timer);
    timer = undefined;
  }
  countdown.value = 0;
}

/** 发送邮箱验证码 */
async function handleSendCode() {
  const target = email.value.trim();
  if (!EMAIL_PATTERN.test(target)) {
    message.warning('请输入正确的邮箱地址');
    return;
  }
  if (sending.value || countdown.value > 0) {
    return;
  }
  sending.value = true;
  try {
    await sendEmailCaptchaApi(target);
    message.success('验证码已发送，请查收邮件');
    startCountdown();
  } finally {
    sending.value = false;
  }
}

/** 邮箱验证码登录：交由父组件校验协议同意状态后统一提交 */
function handleLogin() {
  if (!canSubmit.value) {
    message.warning('请输入邮箱与验证码');
    return;
  }
  emit('submit', { code: code.value.trim(), email: email.value.trim() });
}

onBeforeUnmount(() => {
  stopCountdown();
});
</script>

<template>
  <div>
    <div class="mb-6">
      <h2 class="text-2xl font-semibold tracking-tight">邮箱登录 📧</h2>
      <p class="mt-1 text-sm text-muted-foreground">
        使用邮箱验证码登录，无需输入密码
      </p>
    </div>

    <div class="space-y-4">
      <input
        v-model="email"
        :placeholder="$t('authentication.emailTip')"
        autocomplete="email"
        class="h-10 w-full rounded-md border border-input bg-background px-3 text-sm outline-none placeholder:text-muted-foreground focus:border-primary"
        type="email"
        @keydown.enter.prevent="handleLogin"
      />

      <div class="flex gap-2">
        <input
          v-model="code"
          :placeholder="$t('authentication.code')"
          autocomplete="one-time-code"
          class="h-10 min-w-0 flex-1 rounded-md border border-input bg-background px-3 text-sm outline-none placeholder:text-muted-foreground focus:border-primary"
          @keydown.enter.prevent="handleLogin"
        />
        <button
          :disabled="sending || countdown > 0"
          class="h-10 w-28 shrink-0 rounded-md border border-input bg-background text-sm transition-colors hover:bg-accent disabled:cursor-not-allowed disabled:opacity-50"
          type="button"
          @click="handleSendCode"
        >
          {{ sendButtonText }}
        </button>
      </div>

      <button
        :class="{ 'cursor-wait': loading }"
        :disabled="loading"
        class="h-10 w-full rounded-md bg-primary text-sm font-medium text-primary-foreground transition-colors hover:bg-primary/90 disabled:opacity-50"
        type="button"
        @click="handleLogin"
      >
        {{ $t('common.login') }}
      </button>

      <button
        class="h-10 w-full rounded-md border border-input bg-background text-sm transition-colors hover:bg-accent"
        type="button"
        @click="emit('back')"
      >
        {{ $t('common.back') }}
      </button>
    </div>
  </div>
</template>
