<script setup lang="ts">
import type { SeqnoGenerateResp, SeqnoParams, WebOption } from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Alert,
  Button,
  Card,
  Form,
  Input,
  InputNumber,
  Select,
  Space,
  Tag,
  message,
} from 'ant-design-vue';

import { generateSeqnoApi, getSeqnoSceneOptions } from '#/api';

const sceneOptions = ref<WebOption[]>([]);
const loading = ref(false);
const result = ref<null | SeqnoGenerateResp>(null);

const form = reactive<{
  count: number;
  paramsText: string;
  sceneCode?: string;
}>({
  sceneCode: undefined,
  count: 10,
  paramsText: '',
});

function parseParams(): SeqnoParams | undefined {
  const text = form.paramsText?.trim();
  if (!text) {
    return undefined;
  }
  try {
    const parsed = JSON.parse(text) as unknown;
    if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) {
      throw new Error('not an object');
    }
    return parsed as SeqnoParams;
  } catch {
    message.warning('模板参数必须是 JSON 对象，例如 {"channel":"WEB"}');
    return undefined;
  }
}

async function handleGenerate() {
  if (!form.sceneCode) {
    message.warning('请先选择发号场景');
    return;
  }
  if (!Number.isInteger(form.count) || form.count < 1 || form.count > 1000) {
    message.warning('获取数量须在 1..1000 之间');
    return;
  }
  const params = parseParams();
  if (form.paramsText?.trim() && !params) {
    return;
  }
  loading.value = true;
  try {
    result.value = await generateSeqnoApi({
      sceneCode: form.sceneCode,
      count: form.count,
      ...(params ? { params } : {}),
    });
    message.success(`成功获取 ${result.value.codes?.length ?? 0} 个编码`);
  } finally {
    loading.value = false;
  }
}

async function handleCopy() {
  const codes = result.value?.codes ?? [];
  if (codes.length === 0) {
    return;
  }
  try {
    await navigator.clipboard.writeText(codes.join('\n'));
    message.success('已复制到剪贴板');
  } catch {
    message.warning('复制失败，请手动选择复制');
  }
}

onMounted(() => {
  getSeqnoSceneOptions().then((options) => {
    sceneOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Alert
      class="mb-4 [&_.ant-alert-message]:text-[13px] [&_.ant-alert-description]:text-xs"
      message="取号调试说明"
      show-icon
      type="warning"
    >
      <template #description>
        <ul class="ml-4 list-disc space-y-1">
          <li>此页面调用真实的原子批量发号接口，会消耗流水并写入发号记录，请谨慎操作。</li>
          <li>生产环境应由业务服务一次拉取一批编码后在本地缓存，避免频繁远程调用。</li>
          <li>模板含 param 段时，请在下方以 JSON 对象提供对应参数，例如 {"channel":"WEB"}。</li>
        </ul>
      </template>
    </Alert>

    <Card title="取号参数">
      <Form :label-col="{ span: 4 }" :wrapper-col="{ span: 14 }">
        <Form.Item label="发号场景" required>
          <Select
            v-model:value="form.sceneCode"
            class="w-80"
            placeholder="请选择场景"
            option-filter-prop="label"
            show-search
            :options="sceneOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="获取数量" required>
          <InputNumber v-model:value="form.count" :min="1" :max="1000" class="w-40" />
          <span class="ml-3 text-xs text-muted-foreground">单次上限 1000</span>
        </Form.Item>
        <Form.Item label="模板参数">
          <Input.TextArea
            v-model:value="form.paramsText"
            :auto-size="{ minRows: 2, maxRows: 4 }"
            placeholder='JSON 对象，如 {"channel":"WEB"}；模板无 param 段可留空'
          />
        </Form.Item>
        <Form.Item :wrapper-col="{ offset: 4, span: 14 }">
          <Space>
            <Button :loading="loading" type="primary" @click="handleGenerate">获取编码</Button>
            <Button :disabled="!result?.codes?.length" @click="handleCopy">复制全部</Button>
          </Space>
        </Form.Item>
      </Form>
    </Card>

    <Card v-if="result" class="mt-4" title="发号结果">
      <div class="mb-3 flex flex-wrap gap-x-8 gap-y-1 text-xs text-muted-foreground">
        <span>场景编码：<span class="font-mono">{{ result.sceneCode }}</span></span>
        <span>起始流水：<span class="font-mono">{{ result.seqValue }}</span></span>
        <span>周期键：<span class="font-mono">{{ result.bizDate }}</span></span>
        <span>数量：<span class="font-mono">{{ result.codes?.length ?? 0 }}</span></span>
      </div>
      <div class="flex flex-wrap gap-2">
        <Tag v-for="(code, index) in result.codes ?? []" :key="index" color="blue">
          <span class="font-mono">{{ code }}</span>
        </Tag>
      </div>
    </Card>
  </Page>
</template>
