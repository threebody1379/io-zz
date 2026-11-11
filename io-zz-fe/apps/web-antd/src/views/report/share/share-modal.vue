<script setup lang="ts">
/**
 * 报表分享配置弹窗（无表方案）：设置刷新频率（最低 30 秒）与有效期，直接把参数编码进 code
 * 并生成对外分享链接。链接本身即授权，过期时间到后自动失效；如需全部作废可旋转服务端 salt。
 */
import dayjs, { type Dayjs } from 'dayjs';
import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Button,
  DatePicker,
  Drawer,
  Form,
  Input,
  Radio,
  Select,
  Space,
  Spin,
  message,
} from 'ant-design-vue';

import {
  generateReportShareLinkApi,
  type ReportShareShortLink,
} from '#/api';

const props = defineProps<{
  open: boolean;
  reportId: number;
  reportName?: string;
}>();

const emit = defineEmits<{ 'update:open': [boolean] }>();

/** 刷新频率预设（秒），最低 30 */
const REFRESH_PRESETS = [30, 60, 300, 900, 1800, 3600];

/** 有效期类型 */
type ExpireType = 'PERMANENT' | '1d' | '7d' | '30d' | 'CUSTOM';

const saving = ref(false);
const form = reactive<{
  refreshInterval: number;
  expireType: ExpireType;
  expireAt?: Dayjs;
}>({
  refreshInterval: 30,
  expireType: 'PERMANENT',
  expireAt: undefined,
});

/** 生成结果 */
const result = ref<ReportShareShortLink>();
const longUrl = ref('');

function resolveExpireAt(): string | undefined {
  switch (form.expireType) {
    case '1d':
      return dayjs().add(1, 'day').toISOString();
    case '7d':
      return dayjs().add(7, 'day').toISOString();
    case '30d':
      return dayjs().add(30, 'day').toISOString();
    case 'CUSTOM':
      return form.expireAt?.toISOString();
    case 'PERMANENT':
    default:
      return undefined;
  }
}

async function handleSubmit() {
  if (form.expireType === 'CUSTOM' && !form.expireAt) {
    message.error('请选择自定义有效期');
    return;
  }
  saving.value = true;
  try {
    const link = await generateReportShareLinkApi({
      reportId: props.reportId,
      refreshInterval: form.refreshInterval,
      expireAt: resolveExpireAt(),
    });
    result.value = link;
    longUrl.value = `${window.location.origin}/share/report/${link.code}`;
    message.success('分享链接已生成');
  } finally {
    saving.value = false;
  }
}

async function copy(text: string) {
  try {
    await navigator.clipboard.writeText(text);
    message.success('已复制到剪贴板');
  } catch {
    message.error('复制失败，请手动复制');
  }
}

const refreshOptions = computed(() =>
  REFRESH_PRESETS.map((s) => ({ label: `${s} 秒`, value: s })),
);

watch(
  () => props.open,
  (open) => {
    if (open) {
      result.value = undefined;
      longUrl.value = '';
    }
  },
);
</script>

<template>
  <Drawer
    :open="open"
    :title="`分享报表：${reportName || ''}`"
    width="520px"
    @update:open="(v: boolean) => emit('update:open', v)"
  >
    <Spin :spinning="saving">
      <Form :label-col="{ span: 6 }" :wrapper-col="{ span: 16 }">
        <Form.Item label="刷新频率" required>
          <Select v-model:value="form.refreshInterval" :options="refreshOptions" />
          <div class="mt-1 text-xs text-text-tertiary">
            分享页按此间隔自动重新取数，最低 30 秒
          </div>
        </Form.Item>

        <Form.Item label="有效期" required>
          <Radio.Group v-model:value="form.expireType">
            <Space direction="vertical">
              <Radio value="PERMANENT">长期有效</Radio>
              <Radio value="1d">1 天</Radio>
              <Radio value="7d">7 天</Radio>
              <Radio value="30d">30 天</Radio>
              <Radio value="CUSTOM">自定义</Radio>
            </Space>
          </Radio.Group>
          <DatePicker
            v-if="form.expireType === 'CUSTOM'"
            v-model:value="form.expireAt"
            class="mt-2 w-full"
            :disabled-date="(d: Dayjs) => d.isBefore(dayjs(), 'day')"
            placeholder="选择有效期截止时间"
            show-time
          />
        </Form.Item>
      </Form>

      <Alert
        v-if="result"
        class="mt-2"
        type="success"
        show-icon
      >
        <template #message> 分享链接已生成 </template>
        <template #description>
          <div class="flex flex-col gap-2">
            <div>
              <div class="mb-1 text-xs text-text-tertiary">短链接</div>
              <Space class="w-full">
                <Input :value="result.shortUrl" readonly class="flex-1" />
                <Button size="small" @click="copy(result.shortUrl)">
                  复制
                </Button>
              </Space>
            </div>
            <div>
              <div class="mb-1 text-xs text-text-tertiary">
                长链接（免登录，过期自动失效）
              </div>
              <Space class="w-full">
                <Input :value="longUrl" readonly class="flex-1" />
                <Button size="small" @click="copy(longUrl)"> 复制 </Button>
              </Space>
            </div>
          </div>
        </template>
      </Alert>
    </Spin>

    <template #footer>
      <Space class="flex w-full justify-end">
        <Button @click="emit('update:open', false)">关闭</Button>
        <Button :loading="saving" type="primary" @click="handleSubmit">
          生成分享链接
        </Button>
      </Space>
    </template>
  </Drawer>
</template>
