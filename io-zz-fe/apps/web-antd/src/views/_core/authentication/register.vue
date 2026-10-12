<script lang="ts" setup>
import type { VbenFormSchema } from '@vben/common-ui';
import type { Recordable } from '@vben/types';

import { computed, h, onMounted, ref } from 'vue';

import { AuthenticationRegister, z } from '@vben/common-ui';
import { $t } from '@vben/locales';

import { registerApi } from '#/api/auth';
import { message } from 'ant-design-vue';
import { useRoute, useRouter } from 'vue-router';

defineOptions({ name: 'Register' });

const loading = ref(false);
const router = useRouter();
const route = useRoute();
/** 注册表单组件实例，用于通过 formApi 预填 query 参数 */
const registerRef = ref();

/**
 * URL query 中携带的参数（仅取有值项，数组取首项）：
 * 用于预填表单，并锁定对应字段不可修改
 */
const queryValues = computed<Record<string, string>>(() => {
  const values: Record<string, string> = {};
  for (const [key, value] of Object.entries(route.query)) {
    if (value != null && value !== '') {
      values[key] = Array.isArray(value) ? value[0] : value;
    }
  }
  return values;
});

/** query 传入的字段名：这些字段预填后不允许修改 */
const lockedFields = computed(() => new Set(Object.keys(queryValues.value)));

/**
 * 若访问 /auth/register 时携带 query 参数（如 ?invitationCode=77489575），
 * 将其中与表单字段同名的参数预填进表单；无匹配参数则忽略（setValues 会按字段名过滤）。
 */
onMounted(async () => {
  if (Object.keys(queryValues.value).length === 0) {
    return;
  }
  const formApi = registerRef.value?.getFormApi?.();
  if (formApi) {
    await formApi.setValues(queryValues.value);
  }
});

const formSchema = computed((): VbenFormSchema[] => {
  const schema: VbenFormSchema[] = [
    {
      component: 'VbenInput',
      componentProps: {
        maxlength: 8,
        placeholder: '请输入8位邀请码',
      },
      fieldName: 'invitationCode',
      label: '邀请码',
      rules: z
        .string()
        .min(1, { message: '请输入邀请码' })
        .refine((value) => /^\d{8}$/.test(value), {
          message: '邀请码为8位数字',
        }),
    },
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
        passwordStrength: true,
        placeholder: $t('authentication.password'),
      },
      fieldName: 'password',
      label: $t('authentication.password'),
      renderComponentContent() {
        return {
          strengthText: () => $t('authentication.passwordStrength'),
        };
      },
      rules: z.string().min(1, { message: $t('authentication.passwordTip') }),
    },
    {
      component: 'VbenInputPassword',
      componentProps: {
        placeholder: $t('authentication.confirmPassword'),
      },
      dependencies: {
        rules(values) {
          const { password } = values;
          return z
            .string({ error: $t('authentication.passwordTip') })
            .min(1, { message: $t('authentication.passwordTip') })
            .refine((value) => value === password, {
              message: $t('authentication.confirmPasswordTip'),
            });
        },
        triggerFields: ['password'],
      },
      fieldName: 'confirmPassword',
      label: $t('authentication.confirmPassword'),
    },
    {
      component: 'VbenCheckbox',
      fieldName: 'agreePolicy',
      // 关键修复：form 默认把 VbenCheckbox 按 `checked` 事件绑定，但本项目
      // VbenCheckbox 使用 defineModel（modelValue / update:modelValue），
      // 两者不匹配会导致勾选值永远回写不进表单、agreePolicy 恒为 false，
      // 校验始终失败、一直提示“请同意”。用 modelPropName 覆盖为 modelValue
      // 即可让勾选状态正确回写。
      modelPropName: 'modelValue',
      // 协议名仅作展示文本，整段（含文字）点击均可勾选；查看链接放在表单下方。
      renderComponentContent: () => ({
        default: () =>
          h('span', [
            $t('authentication.agree'),
            '《',
            $t('authentication.privacyPolicy'),
            '》',
            ' 与《',
            $t('authentication.terms'),
            '》',
          ]),
      }),
      rules: z.boolean().refine((value) => !!value, {
        message: $t('authentication.agreeTip'),
      }),
    },
  ];
  // query 传入的字段：预填后禁用，不允许再修改
  return schema.map((item) =>
    item.fieldName && lockedFields.value.has(String(item.fieldName))
      ? { ...item, componentProps: { ...item.componentProps, disabled: true } }
      : item,
  );
});

async function handleSubmit(value: Recordable<any>) {
  const { password, username, invitationCode } = value ?? {};
  if (!username || !password || !invitationCode) {
    return;
  }
  loading.value = true;
  try {
    await registerApi({ password, username, invitationCode });
    // 先跳转登录页，避免 message 调用异常阻断导航；提示作为副作用后补
    await router.push('/auth/login');
    message.success('注册成功，请登录');
  } catch {
    // 错误提示由请求层拦截器统一处理，这里仅结束 loading
  } finally {
    loading.value = false;
  }
}
</script>

<template>
  <AuthenticationRegister
    ref="registerRef"
    :form-schema="formSchema"
    :loading="loading"
    @submit="handleSubmit"
  />
  <div class="mt-3 flex justify-center gap-4 text-xs text-muted-foreground">
    <a
      class="vben-link"
      href="/auth/privacy-policy"
      rel="noopener noreferrer"
      target="_blank"
    >
      查看隐私政策
    </a>
    <a
      class="vben-link"
      href="/auth/privacy-policy"
      rel="noopener noreferrer"
      target="_blank"
    >
      查看服务条款
    </a>
  </div>
</template>
