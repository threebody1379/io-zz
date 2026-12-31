<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  ReportDataSourceDTO,
  ReportDataSourceTestParams,
  ReportDataSourceTestResult,
  ReportDataSourceType,
  ReportDataSourceUpsertParams,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Alert,
  Button,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Space,
  Spin,
  Tag,
} from 'ant-design-vue';

import {
  getReportDataSourceDetailApi,
  getReportDataSourceWebOptionsApi,
  testReportDataSourceApi,
  upsertReportDataSourceApi,
} from '#/api';

/** 编辑时的数据源 ID，不传或为空表示新增 */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 数据源类型选项（web-options 返回，ext 携带默认驱动/端口/测试语句） */
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

const loading = ref(false);
const saving = ref(false);
const testing = ref(false);
const testResult = ref<ReportDataSourceTestResult>();

const formRef = ref();
const form = reactive<{
  code: string;
  databaseName?: string;
  description?: string;
  driverClass?: string;
  host?: string;
  id?: number;
  jdbcUrl?: string;
  name: string;
  params?: string;
  password?: string;
  port?: number;
  priority?: number;
  schemaName?: string;
  status?: EnableStatus;
  testQuery?: string;
  type?: ReportDataSourceType;
  username?: string;
}>({
  code: '',
  name: '',
  type: 'MYSQL',
  status: 'ENABLE',
  priority: 1,
});

const rules: Record<string, RuleObject | RuleObject[]> = {
  code: [
    { required: true, message: '请输入数据源编码', trigger: 'blur' },
    {
      pattern: /^[A-Za-z0-9_-]{1,64}$/,
      message: '只能包含字母、数字、下划线、中划线，长度 1~64',
      trigger: 'blur',
    },
  ],
  name: [{ required: true, message: '请输入数据源名称', trigger: 'blur' }],
  type: [{ required: true, message: '请选择数据源类型', trigger: 'change' }],
};

/** 当前类型 ext：默认驱动、默认端口、默认测试语句 */
const typeExt = computed(() => {
  const option = typeOptions.value.find((item) => item.code === form.type);
  return (option?.ext ?? {}) as {
    defaultPort?: number;
    driverClass?: string;
    testQuery?: string;
  };
});

/** OTHER 类型必须显式填 jdbcUrl 与 driverClass */
const isOther = computed(() => form.type === 'OTHER');

function resetForm() {
  form.id = undefined;
  form.code = '';
  form.name = '';
  form.type = 'MYSQL';
  form.host = undefined;
  form.port = undefined;
  form.databaseName = undefined;
  form.schemaName = undefined;
  form.jdbcUrl = undefined;
  form.driverClass = undefined;
  form.username = undefined;
  form.password = undefined;
  form.testQuery = undefined;
  form.params = undefined;
  form.description = undefined;
  form.status = 'ENABLE';
  form.priority = 1;
  testResult.value = undefined;
}

async function loadOptions() {
  const options = await getReportDataSourceWebOptionsApi();
  typeOptions.value = options.types ?? [];
  statusOptions.value = options.statuses ?? [];
}

function applyDetail(detail: ReportDataSourceDTO) {
  form.id = detail.id;
  form.code = detail.code ?? '';
  form.name = detail.name ?? '';
  form.type = detail.type ?? 'MYSQL';
  form.host = detail.host ?? undefined;
  form.port = detail.port ?? undefined;
  form.databaseName = detail.databaseName ?? undefined;
  form.schemaName = detail.schemaName ?? undefined;
  form.jdbcUrl = detail.jdbcUrl ?? undefined;
  form.driverClass = detail.driverClass ?? undefined;
  form.username = detail.username ?? undefined;
  form.testQuery = detail.testQuery ?? undefined;
  form.params = detail.params ?? undefined;
  form.description = detail.description ?? undefined;
  form.status = detail.status ?? 'ENABLE';
  form.priority = detail.priority ?? 1;
}

/** 类型切换：清空 JDBC URL 并带出类型默认端口，避免与旧类型配置混用 */
function handleTypeChange(type?: ReportDataSourceType) {
  form.jdbcUrl = undefined;
  form.driverClass = undefined;
  form.testQuery = undefined;
  form.port = typeExt.value.defaultPort || undefined;
  testResult.value = undefined;
  if (type === 'OTHER') {
    // OTHER 必须显式填写驱动类与 URL
    form.host = undefined;
    form.port = undefined;
    form.databaseName = undefined;
  }
}

/** 组装测试/保存参数：空密码不传，避免覆盖已保存密码 */
function buildConnectionParams(): ReportDataSourceTestParams {
  return {
    ...(form.id ? { id: form.id } : {}),
    ...(form.type ? { type: form.type } : {}),
    ...(form.host ? { host: form.host } : {}),
    ...(form.port ? { port: form.port } : {}),
    ...(form.databaseName ? { databaseName: form.databaseName } : {}),
    ...(form.jdbcUrl ? { jdbcUrl: form.jdbcUrl } : {}),
    ...(form.driverClass ? { driverClass: form.driverClass } : {}),
    ...(form.username ? { username: form.username } : {}),
    ...(form.password ? { password: form.password } : {}),
    ...(form.testQuery ? { testQuery: form.testQuery } : {}),
  };
}

/** 连接测试：结果属于正常业务结果，失败也展示在表单内而不是抛错 */
async function handleTest() {
  if (!form.jdbcUrl && (!form.host || !form.databaseName)) {
    message.warning('请填写 JDBC URL，或填写主机与数据库名由系统拼接');
    return;
  }
  testing.value = true;
  testResult.value = undefined;
  try {
    testResult.value = await testReportDataSourceApi(buildConnectionParams());
  } finally {
    testing.value = false;
  }
}

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 * @returns 是否保存成功（校验失败或接口异常返回 false）
 */
async function submit(): Promise<boolean> {
  try {
    await formRef.value?.validate();
  } catch {
    return false;
  }
  if (!form.jdbcUrl && (!form.host || !form.databaseName)) {
    message.warning('请填写 JDBC URL，或填写主机与数据库名由系统拼接');
    return false;
  }
  if (isOther.value && !form.driverClass) {
    message.warning('「其他」类型必须填写 JDBC 驱动类');
    return false;
  }

  const params: ReportDataSourceUpsertParams = {
    code: form.code.trim(),
    name: form.name.trim(),
    type: form.type as ReportDataSourceType,
    ...(form.id ? { id: form.id } : {}),
    ...(form.host ? { host: form.host.trim() } : {}),
    ...(form.port ? { port: form.port } : {}),
    ...(form.databaseName ? { databaseName: form.databaseName.trim() } : {}),
    ...(form.schemaName ? { schemaName: form.schemaName.trim() } : {}),
    ...(form.jdbcUrl ? { jdbcUrl: form.jdbcUrl.trim() } : {}),
    ...(form.driverClass ? { driverClass: form.driverClass.trim() } : {}),
    ...(form.username ? { username: form.username } : {}),
    ...(form.password ? { password: form.password } : {}),
    ...(form.testQuery ? { testQuery: form.testQuery.trim() } : {}),
    ...(form.params ? { params: form.params } : {}),
    ...(form.description ? { description: form.description } : {}),
    ...(form.status ? { status: form.status } : {}),
    ...(form.priority !== undefined ? { priority: form.priority } : {}),
  };

  saving.value = true;
  try {
    await upsertReportDataSourceApi(params);
    message.success(form.id === undefined ? '新增成功' : '修改成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

/** 暴露给抽屉底栏：保存中状态 + 提交方法 */
defineExpose({ saving, submit });

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    try {
      await loadOptions();
      resetForm();
      if (id !== undefined && Number.isInteger(id) && id > 0) {
        applyDetail(await getReportDataSourceDetailApi(id));
      }
    } catch {
      message.error('数据源详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);
</script>

<template>
  <Spin :spinning="loading">
    <Alert class="mb-4" type="info" show-icon>
      <template #message>数据源说明</template>
      <template #description>
        <ul class="ml-4 list-disc space-y-1 text-xs">
          <li>数据源由报表服务直接通过 JDBC 连接，用于设计器选表/预览与报表执行。</li>
          <li>填写完整 JDBC URL 时优先生效；否则按「类型 + 主机 + 端口 + 数据库名」拼接。</li>
          <li>密码不会回显，编辑时留空表示保留原密码。</li>
        </ul>
      </template>
    </Alert>

    <Form
      ref="formRef"
      :label-col="{ span: 6 }"
      :model="form"
      :rules="rules"
      :wrapper-col="{ span: 18 }"
    >
      <div class="mb-2 text-sm font-medium">基础信息</div>
      <Form.Item label="数据源编码" name="code">
        <Input v-model:value="form.code" placeholder="租户内唯一，如 zz_report" />
      </Form.Item>
      <Form.Item label="数据源名称" name="name">
        <Input v-model:value="form.name" placeholder="请输入数据源名称" />
      </Form.Item>
      <Form.Item label="数据库类型" name="type">
        <Select
          v-model:value="form.type"
          :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
          @change="(value) => handleTypeChange(value as ReportDataSourceType)"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="form.status"
          :options="
            statusOptions.map((item) => ({ label: item.name, value: item.code }))
          "
        />
      </Form.Item>
      <Form.Item label="排序优先级" name="priority">
        <InputNumber
          v-model:value="form.priority"
          class="w-full"
          :min="0"
          placeholder="数字越小越靠前"
        />
      </Form.Item>

      <div class="mb-2 mt-4 border-t border-muted pt-4 text-sm font-medium">
        连接信息
      </div>
      <Form.Item label="主机地址" name="host">
        <Input
          v-model:value="form.host"
          :disabled="isOther"
          placeholder="如 127.0.0.1（OTHER 类型可留空）"
        />
      </Form.Item>
      <Form.Item label="端口" name="port">
        <InputNumber
          v-model:value="form.port"
          class="w-full"
          :min="0"
          :max="65535"
          :disabled="isOther"
          :placeholder="typeExt.defaultPort ? `默认 ${typeExt.defaultPort}` : '请输入端口'"
        />
      </Form.Item>
      <Form.Item label="数据库名" name="databaseName">
        <Input
          v-model:value="form.databaseName"
          :disabled="isOther"
          placeholder="Oracle 填 service name，SQL Server 填 database"
        />
      </Form.Item>
      <Form.Item label="模式名" name="schemaName">
        <Input
          v-model:value="form.schemaName"
          placeholder="PostgreSQL / Oracle 需要时填写，如 public"
        />
      </Form.Item>
      <Form.Item label="JDBC URL" name="jdbcUrl">
        <Input
          v-model:value="form.jdbcUrl"
          placeholder="填写后优先于主机/端口/数据库名拼接"
        />
      </Form.Item>
      <Form.Item label="JDBC 驱动类" name="driverClass">
        <Input
          v-model:value="form.driverClass"
          :placeholder="typeExt.driverClass || 'OTHER 类型必填，如 com.example.Driver'"
        />
      </Form.Item>
      <Form.Item label="用户名" name="username">
        <Input v-model:value="form.username" placeholder="数据库用户名" />
      </Form.Item>
      <Form.Item label="密码" name="password">
        <Input.Password
          v-model:value="form.password"
          autocomplete="new-password"
          placeholder="编辑时留空表示不修改"
        />
      </Form.Item>
      <Form.Item label="连接测试语句" name="testQuery">
        <Input
          v-model:value="form.testQuery"
          :placeholder="typeExt.testQuery || '空则按类型默认，如 select 1'"
        />
      </Form.Item>
      <Form.Item label=" ">
        <Space>
          <Button :loading="testing" @click="handleTest">测试连接</Button>
          <span class="text-xs text-muted-foreground">
            未保存的表单也可直接测试当前填写内容
          </span>
        </Space>
      </Form.Item>

      <div v-if="testResult" class="mb-4">
        <Alert
          show-icon
          :type="testResult.success ? 'success' : 'error'"
        >
          <template #message>
            <Space>
              <span>{{ testResult.message || (testResult.success ? '连接成功' : '连接失败') }}</span>
              <Tag :color="testResult.success ? 'green' : 'red'">
                {{ testResult.elapsedMillis ?? 0 }} ms
              </Tag>
            </Space>
          </template>
          <template #description>
            <div v-if="testResult.success" class="text-xs">
              <div>产品：{{ testResult.productName || '-' }} {{ testResult.productVersion || '' }}</div>
              <div class="break-all">URL：{{ testResult.jdbcUrl || '-' }}</div>
              <div class="break-all">驱动：{{ testResult.driverClass || '-' }}</div>
            </div>
            <div v-else class="break-all text-xs">
              {{ testResult.jdbcUrl || '' }}
            </div>
          </template>
        </Alert>
      </div>

      <div class="mb-2 mt-4 border-t border-muted pt-4 text-sm font-medium">
        其他
      </div>
      <Form.Item label="额外连接属性" name="params">
        <Input.TextArea
          v-model:value="form.params"
          :rows="2"
          placeholder="JSON 文本，如 {&quot;useSSL&quot;:&quot;false&quot;}"
        />
      </Form.Item>
      <Form.Item label="说明" name="description">
        <Input.TextArea
          v-model:value="form.description"
          :rows="2"
          placeholder="数据源用途说明"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
