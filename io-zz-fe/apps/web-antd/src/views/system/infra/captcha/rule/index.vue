<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  CaptchaRuleDTO,
  CaptchaRulePageQuery,
  CaptchaRuleStatus,
  CaptchaRuleType,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Card, Drawer, Dropdown, Form, Input, Menu, message, Modal, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  formatRateLimitRule,
  getCaptchaRulePageApi,
  getCaptchaRuleStatusOptions,
  getCaptchaRuleTypeOptions,
  sendCaptchaApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import CaptchaRuleDetail from './detail.vue';
import CaptchaRuleUpsert from './upsert.vue';

const queryForm = reactive<{
  code?: string;
  status?: CaptchaRuleStatus;
  type?: CaptchaRuleType;
}>({
  code: undefined,
  type: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<CaptchaRuleDTO[]>([]);
const total = ref(0);

const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '规则编码', width: 180 },
  { dataIndex: 'type', key: 'type', title: '发送类型', width: 110 },
  { dataIndex: 'templateCode', key: 'templateCode', title: '模板编码', width: 180, ellipsis: true },
  { dataIndex: 'digit', key: 'digit', title: '位数', width: 80 },
  { dataIndex: 'expireSeconds', key: 'expireSeconds', title: '有效时长', width: 110 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'limitRuleText', key: 'limitRuleText', title: '限流规则', width: 220, ellipsis: true },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 200 },
];

function typeText(type?: CaptchaRuleType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function typeColor(type?: CaptchaRuleType) {
  return type === 'SMS' ? 'blue' : 'purple';
}

function statusText(status?: CaptchaRuleStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function statusColor(status?: CaptchaRuleStatus) {
  return status === 'ENABLE' ? 'success' : 'default';
}

/** 有效时长展示：优先折算为分钟 / 小时，否则展示秒 */
function expireText(seconds?: number) {
  if (seconds === undefined || seconds === null) {
    return '-';
  }
  if (seconds % 3600 === 0) {
    return `${seconds / 3600} 小时`;
  }
  if (seconds % 60 === 0) {
    return `${seconds / 60} 分钟`;
  }
  return `${seconds} 秒`;
}

async function loadData() {
  loading.value = true;
  try {
    const { code, type, status } = queryForm;
    const params: CaptchaRulePageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (code) {
      params.code = code;
    }
    if (type) {
      params.type = type;
    }
    if (status) {
      params.status = status;
    }
    const pageData = await getCaptchaRulePageApi(params);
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
  queryForm.code = undefined;
  queryForm.type = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: CaptchaRuleDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: CaptchaRuleDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 测试发送状态 */
const testOpen = ref(false);
const testSending = ref(false);
const testRule = ref<CaptchaRuleDTO | null>(null);
const testRecipient = ref('');

/** 接收方格式校验：短信规则为手机号、邮件规则为邮箱 */
function isRecipientValid(recipient: string, type?: CaptchaRuleType): boolean {
  if (type === 'EMAIL') {
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(recipient);
  }
  return /^1\d{10}$/.test(recipient);
}

/** 打开测试发送弹窗：展示规则信息，按发送类型决定接收方输入 */
function openTest(row: CaptchaRuleDTO) {
  testRule.value = row;
  testRecipient.value = '';
  testOpen.value = true;
}

/** 发送测试验证码（按规则编码 /captcha/send） */
async function handleTestSend() {
  const rule = testRule.value;
  if (!rule?.code) {
    return;
  }
  const recipient = testRecipient.value.trim();
  if (!recipient) {
    message.warning(rule.type === 'EMAIL' ? '请输入测试邮箱' : '请输入测试手机号');
    return;
  }
  if (!isRecipientValid(recipient, rule.type)) {
    message.warning(rule.type === 'EMAIL' ? '邮箱格式不正确' : '手机号格式不正确');
    return;
  }
  testSending.value = true;
  try {
    await sendCaptchaApi({ ruleCode: rule.code, recipient });
    message.success(`验证码已发送至 ${recipient}，可在「验证码记录」中查看`);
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
const upsertRef = ref<InstanceType<typeof CaptchaRuleUpsert>>();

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
  getCaptchaRuleTypeOptions().then((options) => {
    typeOptions.value = options;
  });
  getCaptchaRuleStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="规则编码" name="code">
          <Input v-model:value="queryForm.code" allow-clear class="w-44" placeholder="规则编码" />
        </Form.Item>
        <Form.Item label="发送类型" name="type">
          <Select
            v-model:value="queryForm.type"
            allow-clear
            class="w-40"
            placeholder="请选择类型"
            :options="typeOptions.map((item) => ({ label: item.name, value: item.code }))"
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
        :scroll="{ x: 1600 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">
            <Tag :color="typeColor((record as CaptchaRuleDTO).type)">
              {{ typeText((record as CaptchaRuleDTO).type) }}
            </Tag>
          </template>
          <template v-if="column.key === 'expireSeconds'">
            {{ expireText((record as CaptchaRuleDTO).expireSeconds) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as CaptchaRuleDTO).status)">
              {{ statusText((record as CaptchaRuleDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'limitRuleText'">
            <span :title="formatRateLimitRule((record as CaptchaRuleDTO).limitRule)">
              {{ formatRateLimitRule((record as CaptchaRuleDTO).limitRule) || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as CaptchaRuleDTO).createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as CaptchaRuleDTO).modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button size="small" type="link" @click="openDetail(record as CaptchaRuleDTO)">
                详情
              </Button>
              <Dropdown>
                <Button size="small" type="link">更多</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item key="test" @click="openTest(record as CaptchaRuleDTO)">测试</Menu.Item>
                    <Menu.Item key="edit" @click="openEdit(record as CaptchaRuleDTO)">修改</Menu.Item>
                  </Menu>
                </template>
              </Dropdown>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer v-model:open="detailOpen" placement="right" title="验证码规则详情" width="720px">
      <CaptchaRuleDetail :id="detailId" />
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
      <CaptchaRuleUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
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
      ok-text="发送验证码"
      title="发送测试验证码"
      @ok="handleTestSend"
    >
      <div class="mb-4 text-xs text-muted-foreground">
        将按规则配置生成验证码并发送到接收方：短信规则填手机号、邮件规则填邮箱；发送结果可在「验证码记录」中查看。
      </div>
      <div v-if="testRule" class="mb-3 flex flex-wrap items-center gap-1 text-sm">
        <span class="text-muted-foreground">规则：</span>
        <Tag>{{ testRule.code }}</Tag>
        <Tag :color="typeColor(testRule.type)">{{ typeText(testRule.type) }}</Tag>
        <span v-if="testRule.templateCode" class="ml-1 text-xs text-muted-foreground">
          模板：{{ testRule.templateCode }}
        </span>
      </div>
      <div class="mb-1 text-sm">
        接收{{ testRule?.type === 'EMAIL' ? '邮箱' : '手机号' }}<span class="text-red-500">*</span>
      </div>
      <Input
        v-model:value="testRecipient"
        allow-clear
        placeholder="输入要接收验证码的手机号或邮箱"
      />
    </Modal>
  </Page>
</template>
