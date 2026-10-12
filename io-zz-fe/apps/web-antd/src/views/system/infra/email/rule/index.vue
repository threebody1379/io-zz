<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EmailRuleDTO,
  EmailRulePageQuery,
  EmailRuleStatus,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Drawer,
  Dropdown,
  Form,
  Input,
  Menu,
  message,
  Modal,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  formatRateLimitRule,
  getEmailProviderListApi,
  getEmailRuleContentBuilderOptions,
  getEmailRuleFeatureOptions,
  getEmailRulePageApi,
  getEmailRuleStatusOptions,
  syncSendEmailApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import EmailRuleDetail from './detail.vue';
import EmailRuleUpsert from './upsert.vue';

const queryForm = reactive<{
  code?: string;
  contentBuilder?: string;
  nameLike?: string;
  providerCode?: string;
  status?: EmailRuleStatus;
}>({
  nameLike: undefined,
  code: undefined,
  providerCode: undefined,
  contentBuilder: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<EmailRuleDTO[]>([]);
const total = ref(0);

const providerOptions = ref<WebOption[]>([]);
const contentBuilderOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();

// 测试发送
const testOpen = ref(false);
const testSending = ref(false);
const testRule = ref<EmailRuleDTO | null>(null);
const testForm = reactive<{
  recipients: string;
}>({
  recipients: '',
});
/** 模板参数（KV 行） */
const testParams = ref<{ key: string; value: string }[]>([]);

const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '规则名称', width: 160 },
  { dataIndex: 'code', key: 'code', title: '规则编码', width: 160 },
  { dataIndex: 'providerCode', key: 'providerCode', title: '供应商', width: 160 },
  { dataIndex: 'contentBuilder', key: 'contentBuilder', title: '内容构建器', width: 160 },
  { dataIndex: 'defaultSubject', key: 'defaultSubject', title: '默认主题', width: 180, ellipsis: true },
  { dataIndex: 'priority', key: 'priority', title: '优先级', width: 90 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'limitRuleText', key: 'limitRuleText', title: '限流规则', width: 200, ellipsis: true },
  { dataIndex: 'features', key: 'features', title: '特性', width: 200 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 220 },
];

function providerText(row: EmailRuleDTO) {
  return row.provider?.name ?? row.providerCode ?? '-';
}

function contentBuilderText(code?: string) {
  return contentBuilderOptions.value.find((item) => item.code === code)?.name ?? code ?? '-';
}

function featureText(feature?: string) {
  return featureOptions.value.find((item) => item.code === feature)?.name ?? feature ?? feature;
}

function statusText(status?: EmailRuleStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function statusColor(status?: EmailRuleStatus) {
  switch (status) {
    case 'ENABLED':
      return 'success';
    case 'PENDING':
      return 'warning';
    case 'DISABLED':
      return 'default';
    default:
      return 'default';
  }
}

async function loadData() {
  loading.value = true;
  try {
    const { nameLike, code, providerCode, contentBuilder, status } = queryForm;
    const params: EmailRulePageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (code) {
      params.code = code;
    }
    if (providerCode) {
      params.providerCode = providerCode;
    }
    if (contentBuilder) {
      params.contentBuilder = contentBuilder;
    }
    if (status) {
      params.status = status;
    }
    const pageData = await getEmailRulePageApi(params);
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
  } finally {
    loading.value = false;
  }
}

function handleSearch() {
  pager.current = 1;
  loadData();
}

function handleReset() {
  queryForm.nameLike = undefined;
  queryForm.code = undefined;
  queryForm.providerCode = undefined;
  queryForm.contentBuilder = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: EmailRuleDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: EmailRuleDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/**
 * 打开测试发送弹窗：自动带入规则编码与默认收件人
 * @description 走后端 /email/sync-send 同步发送，按规则编码自动匹配主题、
 * 内容构建器与模板（见 api/system/infra/email.ts）
 */
function openTest(row: EmailRuleDTO) {
  testRule.value = row;
  testForm.recipients = row.defaultRecipients ?? '';
  testParams.value = [{ key: '', value: '' }];
  testOpen.value = true;
}

function addTestParam() {
  testParams.value.push({ key: '', value: '' });
}

function removeTestParam(index: number) {
  testParams.value.splice(index, 1);
}

/** 收集已填写的 KV 模板参数（忽略空变量名） */
function buildTestParams(): Record<string, unknown> {
  const params: Record<string, unknown> = {};
  for (const item of testParams.value) {
    const key = item.key.trim();
    if (!key) {
      continue;
    }
    params[key] = item.value;
  }
  return params;
}

async function handleTestSend() {
  const rule = testRule.value;
  if (!rule?.code) {
    return;
  }
  const recipients = testForm.recipients.trim();
  if (!recipients) {
    message.warning('请填写收件人邮箱，或先在规则中配置默认收件人');
    return;
  }
  testSending.value = true;
  try {
    await syncSendEmailApi({
      code: rule.code,
      recipients,
      params: buildTestParams(),
    });
    message.success('测试邮件已发送，结果可在「发送日志」中查看');
    testOpen.value = false;
  } finally {
    testSending.value = false;
  }
}

function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) {
    return;
  }
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

/** 新增/修改表单实例：抽屉底栏按钮通过它提交 */
const upsertRef = ref<InstanceType<typeof EmailRuleUpsert>>();

/** 底栏保存：校验与提交由表单组件内部完成，成功后由其 emit success 关闭抽屉 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

function handleUpsertCancel() {
  upsertOpen.value = false;
}

onMounted(() => {
  loadData();
  getEmailProviderListApi().then((list) => {
    providerOptions.value = list.map((item) => ({
      code: item.code ?? '',
      name: item.name ?? item.code ?? '',
    }));
  });
  getEmailRuleContentBuilderOptions().then((options) => {
    contentBuilderOptions.value = options;
  });
  getEmailRuleFeatureOptions().then((options) => {
    featureOptions.value = options;
  });
  getEmailRuleStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-44"
            placeholder="规则名称模糊匹配"
          />
        </Form.Item>
        <Form.Item label="编码" name="code">
          <Input v-model:value="queryForm.code" allow-clear class="w-44" placeholder="规则编码" />
        </Form.Item>
        <Form.Item label="供应商" name="providerCode">
          <Select
            v-model:value="queryForm.providerCode"
            allow-clear
            class="w-44"
            placeholder="请选择供应商"
            :options="providerOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="内容构建器" name="contentBuilder">
          <Select
            v-model:value="queryForm.contentBuilder"
            allow-clear
            class="w-44"
            placeholder="请选择构建器"
            :options="contentBuilderOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-40"
            placeholder="请选择状态"
            :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
          />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <!-- 表头新增 -->
      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openCreate">新增规则</Button>
      </div>

      <!-- 数据表格 -->
      <Table
        :columns="columns"
        :data-source="records"
        :loading="loading"
        :pagination="{
          current: pager.current,
          pageSize: pager.pageSize,
          showSizeChanger: true,
          showTotal: (t: number) => `共 ${t} 条`,
          total,
        }"
        :scroll="{ x: 1500 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'providerCode'">
            {{ providerText(record as EmailRuleDTO) }}
          </template>
          <template v-if="column.key === 'contentBuilder'">
            {{ contentBuilderText((record as EmailRuleDTO).contentBuilder) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as EmailRuleDTO).status)">
              {{ statusText((record as EmailRuleDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'limitRuleText'">
            <span :title="formatRateLimitRule((record as EmailRuleDTO).limitRule)">
              {{ formatRateLimitRule((record as EmailRuleDTO).limitRule) || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'features'">
            <template
              v-for="f in (record as EmailRuleDTO).features ?? []"
              :key="f"
            >
              <Tag color="blue">{{ featureText(f) }}</Tag>
            </template>
            <span v-if="!((record as EmailRuleDTO).features ?? []).length">-</span>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as EmailRuleDTO).createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as EmailRuleDTO).modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as EmailRuleDTO)">
                详情
              </Button>
              <Dropdown>
                <Button size="small" type="link">更多</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item key="edit" @click="openEdit(record as EmailRuleDTO)">修改</Menu.Item>
                    <Menu.Item key="test" @click="openTest(record as EmailRuleDTO)">测试</Menu.Item>
                  </Menu>
                </template>
              </Dropdown>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="规则详情"
      width="720px"
    >
      <EmailRuleDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

    <!-- 新增/修改抽屉 -->
    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      :title="upsertId === undefined ? '新增规则' : '修改规则'"
      width="560px"
    >
      <EmailRuleUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <!-- 底栏固定：表单内容滚动时按钮始终可见 -->
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="handleUpsertCancel">取消</Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">
            保存
          </Button>
        </Space>
      </template>
    </Drawer>

    <!-- 测试发送弹窗 -->
    <Modal
      v-model:open="testOpen"
      :confirm-loading="testSending"
      ok-text="发送测试邮件"
      title="测试发送"
      @ok="handleTestSend"
    >
      <div class="mb-4 text-xs text-muted-foreground">
        将按规则编码自动发送：主题取规则默认主题，内容按配置的构建器与模板渲染，结果记入发送日志。
      </div>
      <div v-if="testRule" class="mb-3 text-sm">
        <span class="text-muted-foreground">规则：</span>
        <span class="font-medium">{{ testRule.name }}</span>
        <Tag class="ml-1">{{ testRule.code }}</Tag>
      </div>
      <div class="mb-1 text-sm">收件人<span class="text-red-500">*</span></div>
      <Input
        v-model:value="testForm.recipients"
        allow-clear
        class="mb-1"
        placeholder="多个邮箱用英文逗号分隔，如 a@x.com,b@x.com"
      />
      <div class="mb-3 text-xs text-muted-foreground">
        默认已带入规则默认收件人，可覆盖修改
      </div>
      <div class="mb-1 text-sm">模板参数（可选）</div>
      <div
        v-for="(item, index) in testParams"
        :key="index"
        class="mb-2 flex items-center gap-2"
      >
        <Input v-model:value="item.key" class="w-40" placeholder="变量名" />
        <Input v-model:value="item.value" placeholder="变量值" />
        <Button size="small" type="link" @click="removeTestParam(index)">删除</Button>
      </div>
      <div class="mt-1 flex">
        <Button size="small" type="dashed" @click="addTestParam">+ 添加参数</Button>
      </div>
    </Modal>
  </Page>
</template>
