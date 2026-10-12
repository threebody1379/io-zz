<script lang="ts" setup>
import type { VbenFormSchema } from '@vben/common-ui';

import { computed, ref } from 'vue';

import { AuthenticationLogin, z } from '@vben/common-ui';
import { $t } from '@vben/locales';

import { useAuthStore } from '#/store';

import EmailLogin from './email-login.vue';
import PhoneLogin from './phone-login.vue';

defineOptions({ name: 'Login' });

const authStore = useAuthStore();

/** 登录方式：password 账号密码 / phone 手机号验证码 / email 邮箱验证码 */
type LoginMode = 'email' | 'password' | 'phone';

const loginMode = ref<LoginMode>('password');

/** 登录方式切换标签 */
const loginTabs: { label: string; value: LoginMode }[] = [
  { label: '账号登录', value: 'password' },
  { label: '手机号登录', value: 'phone' },
  { label: '邮箱登录', value: 'email' },
];

const formSchema = computed((): VbenFormSchema[] => {
  return [
    {
      component: 'VbenInput',
      componentProps: {
        placeholder: $t('authentication.usernameTip'),
      },
      fieldName: 'username',
      label: $t('authentication.username'),
      rules: z.string().min(1, { message: $t('authentication.usernameTip') }),
    },
    {
      component: 'VbenInputPassword',
      componentProps: {
        placeholder: $t('authentication.password'),
      },
      fieldName: 'password',
      label: $t('authentication.password'),
      rules: z.string().min(1, { message: $t('authentication.passwordTip') }),
    },
  ];
});
</script>

<template>
  <!-- 登录方式切换：账号密码 / 手机号验证码 / 邮箱验证码 -->
  <div class="mb-6 flex items-center justify-center gap-x-8 text-sm">
    <button
      v-for="tab in loginTabs"
      :key="tab.value"
      :class="
        loginMode === tab.value
          ? 'border-primary text-foreground font-medium'
          : 'border-transparent text-muted-foreground'
      "
      class="border-b-2 pb-1.5 transition-colors"
      type="button"
      @click="loginMode = tab.value"
    >
      {{ tab.label }}
    </button>
  </div>

  <AuthenticationLogin
    v-if="loginMode === 'password'"
    :form-schema="formSchema"
    :loading="authStore.loginLoading"
    :show-code-login="false"
    :show-forget-password="false"
    :show-qrcode-login="false"
    :show-register="true"
    :show-third-party-login="false"
    @submit="authStore.authLogin"
  />
  <PhoneLogin
    v-else-if="loginMode === 'phone'"
    @back="loginMode = 'password'"
  />
  <EmailLogin v-else @back="loginMode = 'password'" />
</template>
