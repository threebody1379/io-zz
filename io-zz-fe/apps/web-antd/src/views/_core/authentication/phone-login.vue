<script lang="ts" setup>
import type { AuthApi } from '#/api';

import { computed, onBeforeUnmount, ref } from 'vue';

import { $t } from '@vben/locales';

import { message } from 'ant-design-vue';

import { sendPhoneCaptchaApi } from '#/api';

defineProps<{ loading?: boolean }>();

const emit = defineEmits<{
  back: [];
  submit: [params: AuthApi.PhoneLoginParams];
}>();

/** 中国大陆手机号格式：1 开头 + 第二位 3-9 + 共 11 位 */
const PHONE_PATTERN = /^1[3-9]\d{9}$/;

/** 验证码重发倒计时（秒），0 表示可发送 */
const COUNTDOWN_SECONDS = 60;

const phone = ref('');
const code = ref('');
const sending = ref(false);
const countdown = ref(0);

/** 倒计时定时器 */
let timer: ReturnType<typeof setInterval> | undefined;

const sendButtonText = computed(() =>
  countdown.value > 0 ? `${countdown.value}s 后重发` : '发送验证码',
);

const canSubmit = computed(
  () => PHONE_PATTERN.test(phone.value.trim()) && code.value.trim().length > 0,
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

/** 发送手机号短信验证码 */
async function handleSendCode() {
  const target = phone.value.trim();
  if (!PHONE_PATTERN.test(target)) {
    message.warning('请输入正确的手机号');
    return;
  }
  if (sending.value || countdown.value > 0) {
    return;
  }
  sending.value = true;
  try {
    await sendPhoneCaptchaApi(target);
    message.success('验证码已发送，请查收短信');
    startCountdown();
  } finally {
    sending.value = false;
  }
}

/** 手机号验证码登录：交由父组件校验协议同意状态后统一提交 */
function handleLogin() {
  if (!canSubmit.value) {
    message.warning('请输入手机号与验证码');
    return;
  }
  emit('submit', { code: code.value.trim(), phone: phone.value.trim() });
}

onBeforeUnmount(() => {
  stopCountdown();
});
</script>

<template>
  <div>
    <div class="mb-6">
      <h2 class="text-2xl font-semibold tracking-tight">手机号登录 📱</h2>
      <p class="mt-1 text-sm text-muted-foreground">
        使用手机短信验证码登录，无需输入密码
      </p>
    </div>

    <div class="space-y-4">
      <input
        v-model="phone"
        :placeholder="$t('authentication.mobileTip')"
        autocomplete="tel"
        class="h-10 w-full rounded-md border border-input bg-background px-3 text-sm outline-none placeholder:text-muted-foreground focus:border-primary"
        inputmode="numeric"
        maxlength="11"
        type="tel"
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
