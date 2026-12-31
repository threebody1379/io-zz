<script lang="ts" setup>
import type { VbenFormSchema } from '@vben/common-ui';
import type { Recordable } from '@vben/types';

import type { AgreementDTO, AuthApi } from '#/api';

import { computed, onMounted, ref } from 'vue';

import { AuthenticationLogin, z } from '@vben/common-ui';
import { $t } from '@vben/locales';

import { Checkbox, message, Modal } from 'ant-design-vue';

import { APP_CODE, getPublishedAgreementsApi } from '#/api';
import RichTextViewer from '#/components/rich-text/RichTextViewer.vue';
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

/**
 * 登录场景需阅读的协议：按当前应用 appCode + LOGIN 场景向后端查询，
 * 匿名可访问；同一协议编码只返回最新启用版本。
 */
const agreements = ref<AgreementDTO[]>([]);
const agreementsLoading = ref(true);
const agreed = ref(false);

/** 协议内容弹窗 */
const previewOpen = ref(false);
const previewAgreement = ref<AgreementDTO>();

onMounted(async () => {
  try {
    agreements.value =
      (await getPublishedAgreementsApi({
        appCode: APP_CODE,
        scene: 'LOGIN',
      })) ?? [];
  } catch {
    // 错误提示由请求层统一处理；协议接口不可用时放行登录，避免整站无法进入
    agreements.value = [];
  } finally {
    agreementsLoading.value = false;
  }
});

function openPreview(item: AgreementDTO) {
  previewAgreement.value = item;
  previewOpen.value = true;
}

/** 三种登录方式共用的前置校验：存在协议时必须勾选才能登录 */
function ensureAgreed() {
  if (agreementsLoading.value) {
    message.warning('协议加载中，请稍候');
    return false;
  }
  if (agreements.value.length === 0) return true;
  if (!agreed.value) {
    message.warning('请先阅读并勾选同意协议');
    return false;
  }
  return true;
}

async function runLogin(doLogin: () => Promise<unknown>) {
  if (!ensureAgreed()) return;
  try {
    await doLogin();
  } catch {
    // 错误提示由请求层统一处理
  }
}

function handlePasswordLogin(values: Recordable<any>) {
  return runLogin(() => authStore.authLogin(values));
}

function handlePhoneLogin(params: AuthApi.PhoneLoginParams) {
  return runLogin(() => authStore.authPhoneLogin(params));
}

function handleEmailLogin(params: AuthApi.EmailLoginParams) {
  return runLogin(() => authStore.authEmailLogin(params));
}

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
  <!-- 单根节点：布局下发的 class / data-side 才能自动继承到登录页容器 -->
  <div>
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
      :show-third-party-login="false"
      @submit="handlePasswordLogin"
    />
    <PhoneLogin
      v-else-if="loginMode === 'phone'"
      :loading="authStore.loginLoading"
      @back="loginMode = 'password'"
      @submit="handlePhoneLogin"
    />
    <EmailLogin
      v-else
      :loading="authStore.loginLoading"
      @back="loginMode = 'password'"
      @submit="handleEmailLogin"
    />

    <div
      v-if="agreementsLoading"
      class="mt-4 text-center text-xs text-muted-foreground"
    >
      协议加载中…
    </div>
    <div v-else-if="agreements.length" class="mt-4 text-xs">
      <Checkbox v-model:checked="agreed">
        <span>我已阅读并同意</span>
        <template v-for="(item, index) in agreements" :key="item.id">
          <button
            class="vben-link"
            type="button"
            @click.stop.prevent="openPreview(item)"
          >
            《{{ item.name }}》
          </button>
          <span v-if="index < agreements.length - 1">、</span>
        </template>
      </Checkbox>
    </div>

    <Modal
      v-model:open="previewOpen"
      :footer="null"
      :title="previewAgreement?.name"
      width="720px"
    >
      <div class="max-h-[60vh] overflow-y-auto">
        <RichTextViewer
          :content="previewAgreement?.content"
          :min-height="200"
        />
      </div>
    </Modal>
  </div>
</template>
