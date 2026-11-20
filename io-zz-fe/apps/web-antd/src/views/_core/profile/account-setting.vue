<script setup lang="ts">
import type { MineAccountDTO } from '#/api';

import { computed, onMounted, onUnmounted, reactive, ref } from 'vue';

import type { RuleObject } from 'ant-design-vue/es/form';

import { Button, Form, Input, message, Spin } from 'ant-design-vue';

import {
  getMineUserApi,
  sendProfileEnsureApi,
  updateMineContactApi,
} from '#/api';

/** 验证码重发冷却时间（秒） */
const RESEND_SECONDS = 60;
/** 邮箱格式（宽松校验，其余规则由后端判定） */
const EMAIL_PATTERN = /^[\w.!#$%&'*+/=?^`{|}~-]+@[\w-]+(?:\.[\w-]+)+$/;
/** 手机号格式（国内 11 位） */
const PHONE_PATTERN = /^1[3-9]\d{9}$/;

/** 当前账号信息（邮箱/手机号） */
const mine = ref<null | MineAccountDTO>(null);
const loading = ref(false);

/** 邮箱修改表单 */
const emailFormRef = ref();
const emailSaving = ref(false);
const emailForm = reactive({ code: '', email: '' });

/** 手机号修改表单 */
const phoneFormRef = ref();
const phoneSaving = ref(false);
const phoneForm = reactive({ code: '', phone: '' });

/**
 * 验证码倒计时
 * @description 发送成功后进入冷却，冷却结束前禁用发送按钮并显示剩余秒数
 */
function useCountdown() {
  const left = ref(0);
  let timer: ReturnType<typeof setInterval> | undefined;

  function stop() {
    if (timer) {
      clearInterval(timer);
      timer = undefined;
    }
    left.value = 0;
  }

  function start(seconds: number = RESEND_SECONDS) {
    stop();
    left.value = seconds;
    timer = setInterval(() => {
      left.value -= 1;
      if (left.value <= 0) {
        stop();
      }
    }, 1000);
  }

  onUnmounted(stop);
  return { left, start, stop };
}

const {
  left: emailCountdownLeft,
  start: startEmailCountdown,
  stop: stopEmailCountdown,
} = useCountdown();
const {
  left: phoneCountdownLeft,
  start: startPhoneCountdown,
  stop: stopPhoneCountdown,
} = useCountdown();

const emailRules = computed<Record<string, RuleObject | RuleObject[]>>(() => ({
  code: [{ message: '请输入邮箱验证码', required: true, trigger: 'blur' }],
  email: [
    { message: '请输入新邮箱', required: true, trigger: 'blur' },
    { message: '请输入正确的邮箱地址', pattern: EMAIL_PATTERN, trigger: 'blur' },
  ],
}));

const phoneRules = computed<Record<string, RuleObject | RuleObject[]>>(() => ({
  code: [{ message: '请输入手机验证码', required: true, trigger: 'blur' }],
  phone: [
    { message: '请输入新手机号', required: true, trigger: 'blur' },
    { message: '请输入正确的手机号', pattern: PHONE_PATTERN, trigger: 'blur' },
  ],
}));

/** 加载当前账号信息（/mine） */
async function loadMine() {
  loading.value = true;
  try {
    mine.value = await getMineUserApi();
  } catch {
    message.error('账号信息加载失败');
  } finally {
    loading.value = false;
  }
}

/** 发送邮箱验证码（先校验新邮箱） */
async function sendEmailCode() {
  if (emailCountdownLeft.value > 0) {
    return;
  }
  let values: { email?: string };
  try {
    values = await emailFormRef.value?.validateFields(['email']);
  } catch {
    // 邮箱校验未通过，不发送
    return;
  }
  try {
    await sendProfileEnsureApi({
      action: 'UPDATE_EMAIL',
      email: values?.email,
    });
    message.success('验证码已发送至新邮箱');
    startEmailCountdown();
  } catch {
    // 失败原因由 requestClient 错误拦截器统一提示
  }
}

/** 保存新邮箱（校验邮箱 + 验证码后提交） */
async function submitEmail() {
  try {
    await emailFormRef.value?.validate();
  } catch {
    return;
  }
  emailSaving.value = true;
  try {
    await updateMineContactApi({
      action: 'UPDATE_EMAIL',
      code: emailForm.code,
      email: emailForm.email,
    });
    message.success('邮箱修改成功');
    emailForm.email = '';
    emailForm.code = '';
    stopEmailCountdown();
    emailFormRef.value?.clearValidate();
    await loadMine();
  } catch {
    // 失败原因（验证码错误/已失效等）由 requestClient 错误拦截器统一提示
  } finally {
    emailSaving.value = false;
  }
}

/** 发送手机验证码（先校验新手机号） */
async function sendPhoneCode() {
  if (phoneCountdownLeft.value > 0) {
    return;
  }
  let values: { phone?: string };
  try {
    values = await phoneFormRef.value?.validateFields(['phone']);
  } catch {
    // 手机号校验未通过，不发送
    return;
  }
  try {
    await sendProfileEnsureApi({
      action: 'UPDATE_PHONE',
      phone: values?.phone,
    });
    message.success('验证码已发送至新手机号');
    startPhoneCountdown();
  } catch {
    // 失败原因由 requestClient 错误拦截器统一提示
  }
}

/** 保存新手机号（校验手机号 + 验证码后提交） */
async function submitPhone() {
  try {
    await phoneFormRef.value?.validate();
  } catch {
    return;
  }
  phoneSaving.value = true;
  try {
    await updateMineContactApi({
      action: 'UPDATE_PHONE',
      code: phoneForm.code,
      phone: phoneForm.phone,
    });
    message.success('手机号修改成功');
    phoneForm.phone = '';
    phoneForm.code = '';
    stopPhoneCountdown();
    phoneFormRef.value?.clearValidate();
    await loadMine();
  } catch {
    // 失败原因（验证码错误/已失效等）由 requestClient 错误拦截器统一提示
  } finally {
    phoneSaving.value = false;
  }
}

onMounted(loadMine);
</script>

<template>
  <Spin :spinning="loading">
    <div class="max-w-3xl">
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">账号设置</span>
        </div>
        <div class="text-xs text-muted-foreground">
          修改邮箱或手机号需先获取验证码，验证通过后方可保存
        </div>

        <!-- 邮箱 -->
        <div class="mt-4">
          <div class="mb-2 text-xs text-muted-foreground">
            当前邮箱：{{ mine?.email || '未设置' }}
          </div>
          <Form
            ref="emailFormRef"
            :label-col="{ span: 4 }"
            :model="emailForm"
            :rules="emailRules"
            :wrapper-col="{ span: 16 }"
          >
            <Form.Item label="新邮箱" name="email">
              <Input
                v-model:value="emailForm.email"
                placeholder="请输入新邮箱"
              />
            </Form.Item>
            <Form.Item label="验证码" name="code">
              <div class="flex gap-2">
                <Input
                  v-model:value="emailForm.code"
                  placeholder="请输入邮箱验证码"
                />
                <Button
                  :disabled="emailCountdownLeft > 0"
                  @click="sendEmailCode"
                >
                  {{
                    emailCountdownLeft > 0
                      ? `${emailCountdownLeft} 秒后重发`
                      : '获取验证码'
                  }}
                </Button>
              </div>
            </Form.Item>
            <Form.Item :wrapper-col="{ offset: 4 }">
              <Button
                :loading="emailSaving"
                type="primary"
                @click="submitEmail"
              >
                保存邮箱
              </Button>
            </Form.Item>
          </Form>
        </div>

        <div class="my-5 border-t border-dashed border-border"></div>

        <!-- 手机号 -->
        <div>
          <div class="mb-2 text-xs text-muted-foreground">
            当前手机号：{{ mine?.phone || '未设置' }}
          </div>
          <Form
            ref="phoneFormRef"
            :label-col="{ span: 4 }"
            :model="phoneForm"
            :rules="phoneRules"
            :wrapper-col="{ span: 16 }"
          >
            <Form.Item label="新手机号" name="phone">
              <Input
                v-model:value="phoneForm.phone"
                :maxlength="11"
                placeholder="请输入新手机号"
              />
            </Form.Item>
            <Form.Item label="验证码" name="code">
              <div class="flex gap-2">
                <Input
                  v-model:value="phoneForm.code"
                  placeholder="请输入手机验证码"
                />
                <Button
                  :disabled="phoneCountdownLeft > 0"
                  @click="sendPhoneCode"
                >
                  {{
                    phoneCountdownLeft > 0
                      ? `${phoneCountdownLeft} 秒后重发`
                      : '获取验证码'
                  }}
                </Button>
              </div>
            </Form.Item>
            <Form.Item :wrapper-col="{ offset: 4 }">
              <Button
                :loading="phoneSaving"
                type="primary"
                @click="submitPhone"
              >
                保存手机号
              </Button>
            </Form.Item>
          </Form>
        </div>
      </section>
    </div>
  </Spin>
</template>
