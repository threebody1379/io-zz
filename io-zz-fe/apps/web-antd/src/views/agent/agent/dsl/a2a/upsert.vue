<script setup lang="ts">
import { reactive, ref, watch } from 'vue';

import { Alert, Form, Input, Switch } from 'ant-design-vue';

/**
 * A2A 远程智能体（A2A）类型配置表单：A2aConfig
 * 字段：systemPrompt / url(远端服务基地址) / agentCardPath(AgentCard 相对路径) / shareState(Boolean)。
 * 通过 url 调用远程（Agent-to-Agent）智能体，agentCardPath 为空时用协议默认 /.well-known/agent.json，
 * shareState 控制是否共享会话状态（默认共享）。
 */

const props = defineProps<{
  config?: Record<string, unknown> | null;
}>();

const formRef = ref();
const form = reactive<{
  agentCardPath?: string;
  shareState: boolean;
  systemPrompt: string;
  url?: string;
}>({
  agentCardPath: undefined,
  shareState: true,
  systemPrompt: '',
  url: undefined,
});

watch(
  () => props.config,
  (config) => {
    const cfg = (config ?? {}) as Record<string, unknown>;
    form.systemPrompt = (cfg.systemPrompt as string) ?? '';
    form.url = (cfg.url as string) || undefined;
    form.agentCardPath = (cfg.agentCardPath as string) || undefined;
    // 后端默认共享（true）：未显式配置时按默认值回显
    form.shareState = cfg.shareState === undefined ? true : Boolean(cfg.shareState);
  },
  { immediate: true },
);

async function validate(): Promise<boolean> {
  try {
    await formRef.value?.validate();
    return true;
  } catch {
    return false;
  }
}

function getConfig(): Record<string, unknown> | null {
  const config: Record<string, unknown> = {};
  const systemPrompt = form.systemPrompt.trim();
  if (systemPrompt) {
    config.systemPrompt = systemPrompt;
  }
  if (form.url?.trim()) {
    config.url = form.url.trim();
  }
  if (form.agentCardPath?.trim()) {
    config.agentCardPath = form.agentCardPath.trim();
  }
  config.shareState = form.shareState;
  return Object.keys(config).length > 0 ? config : null;
}

defineExpose({ getConfig, validate });
</script>

<template>
  <div>
    <Alert
      class="mb-4"
      type="info"
      show-icon
      message="支持 A2A 协议 0.2.5 版本"
      description="请确保远端服务遵循 A2A 0.2.5 协议暴露 AgentCard 与任务接口"
    />
    <Form
      ref="formRef"
      :label-col="{ span: 6 }"
      :model="form"
      :wrapper-col="{ span: 18 }"
    >
      <Form.Item
        label="系统提示词"
        name="systemPrompt"
        :rules="[
          { required: true, message: '请输入系统提示词', trigger: 'blur' },
        ]"
      >
        <Input.TextArea
          v-model:value="form.systemPrompt"
          :auto-size="{ minRows: 3, maxRows: 8 }"
          placeholder="远程智能体的调度/协作准则"
        />
      </Form.Item>
      <Form.Item
        label="远程地址"
        name="url"
        :rules="[{ required: true, message: '请输入远程智能体地址', trigger: 'blur' }]"
      >
        <Input
          v-model:value="form.url"
          placeholder="如 https://remote-agent.example.com/api"
        />
      </Form.Item>
      <Form.Item
        label="Card 路径"
        name="agentCardPath"
        extra="AgentCard 相对路径；留空使用协议默认 /.well-known/agent.json"
      >
        <Input
          v-model:value="form.agentCardPath"
          placeholder="如 /.well-known/agent-card.json"
        />
      </Form.Item>
      <Form.Item label="共享状态" name="shareState">
        <Switch v-model:checked="form.shareState" />
      </Form.Item>
    </Form>
  </div>
</template>
