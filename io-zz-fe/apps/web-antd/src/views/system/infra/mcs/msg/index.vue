<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  McsMsgDTO,
  McsMsgLogStatus,
  McsMsgPageQuery,
  McsMsgStatus,
  McsRuleDTO,
  UserDTO,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Card, Drawer, Dropdown, Form, Input, Menu, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  getMcsMsgPageApi,
  getMcsMsgStatusOptions,
  getMcsPushTypeOptions,
  getMcsRuleListApi,
  getUserPageApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import McsMsgDetail from './detail.vue';
import McsMsgLogList from '../msg-log/index.vue';
import McsMsgUpsert from './upsert.vue';

const queryForm = reactive<{
  bizNo?: string;
  bizType?: string;
  mcsRuleId?: number;
  titleLike?: string;
  userId?: number;
}>({
  titleLike: undefined,
  mcsRuleId: undefined,
  userId: undefined,
  bizType: undefined,
  bizNo: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<McsMsgDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);
const pushTypeOptions = ref<WebOption[]>([]);

/** 来源规则 ID -> 名称（消息规则全量小，list 反查即可） */
const ruleMap = ref<Record<number, string>>({});
/** 规则下拉选项 */
const ruleOptions = ref<{ label: string; value: number }[]>([]);

/** 收件人 ID -> 展示文本（拉前 100 条用户构建，查不到回退 #id） */
const userMap = ref<Record<number, string>>({});

const pushTypeMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = {};
  for (const item of pushTypeOptions.value) {
    if (item.code) {
      map[item.code] = item.name;
    }
  }
  return map;
});

const statusMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = {};
  for (const item of statusOptions.value) {
    if (item.code) {
      map[item.code] = item.name;
    }
  }
  return map;
});

function statusText(status?: McsMsgStatus) {
  if (!status) {
    return '-';
  }
  return statusMap.value[status] ?? status;
}

function statusColor(status?: McsMsgStatus) {
  return status === 'DONE' ? 'success' : 'processing';
}

function pushTypeText(type?: string) {
  if (!type) {
    return '-';
  }
  return pushTypeMap.value[type] ?? type;
}

/** 来源规则展示文本：有规则显示名称，否则表示直发 */
function ruleText(row: McsMsgDTO) {
  if (!row.mcsRuleId) {
    return '直接发送';
  }
  return ruleMap.value[row.mcsRuleId] ?? `规则#${row.mcsRuleId}`;
}

/** 收件人展示文本：用户名优先，查不到回退 #id */
function userText(userId?: number) {
  if (userId === undefined || userId === null) {
    return '-';
  }
  return userMap.value[userId] ?? `用户#${userId}`;
}

/** 行内渠道摘要：按 pushType 去重计数 + 状态色 */
function channelSummary(row: McsMsgDTO) {
  const logs = row.logs ?? [];
  if (logs.length === 0) {
    return [];
  }
  // 同一渠道可能多条日志（重试场景），按 pushType 聚合取最新一条状态
  const latest = new Map<string, McsMsgLogStatus>();
  for (const log of logs) {
    if (!log.pushType) {
      continue;
    }
    latest.set(log.pushType, log.status ?? 'PENDING');
  }
  return [...latest.entries()].map(([type, status]) => ({ type, status }));
}

function logStatusColor(status?: McsMsgLogStatus) {
  switch (status) {
    case 'CONFIRMED':
      return 'success';
    case 'FAILED':
      return 'error';
    case 'PUSHED':
      return 'processing';
    default:
      return 'default';
  }
}

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();

/** 推送记录抽屉 */
const logOpen = ref(false);
const logMsgId = ref<number>();
const logMsgTitle = ref('');

const columns: TableColumnsType = [
  { dataIndex: 'title', key: 'title', title: '标题', width: 220, ellipsis: true },
  { dataIndex: 'user', key: 'user', title: '收件人', width: 140, ellipsis: true },
  { dataIndex: 'mcsRuleId', key: 'mcsRuleId', title: '来源规则', width: 160, ellipsis: true },
  { dataIndex: 'status', key: 'status', title: '投递状态', width: 100 },
  { dataIndex: 'channels', key: 'channels', title: '推送渠道', width: 200 },
  { dataIndex: 'bizType', key: 'bizType', title: '业务类型', width: 110 },
  { dataIndex: 'bizNo', key: 'bizNo', title: '业务单号', width: 150, ellipsis: true },
  { dataIndex: 'createTime', key: 'createTime', title: '发送时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 200 },
];

async function loadData() {
  loading.value = true;
  try {
    const { titleLike, mcsRuleId, userId, bizType, bizNo } = queryForm;
    const params: McsMsgPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (titleLike) {
      params.titleLike = titleLike;
    }
    if (mcsRuleId !== undefined && mcsRuleId !== null) {
      params.mcsRuleId = mcsRuleId;
    }
    if (userId !== undefined && userId !== null) {
      params.userId = userId;
    }
    if (bizType) {
      params.bizType = bizType;
    }
    if (bizNo) {
      params.bizNo = bizNo;
    }
    const pageData = await getMcsMsgPageApi(params);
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
  queryForm.titleLike = undefined;
  queryForm.mcsRuleId = undefined;
  queryForm.userId = undefined;
  queryForm.bizType = undefined;
  queryForm.bizNo = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: McsMsgDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: McsMsgDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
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

/** 打开推送记录抽屉 */
function openLogs(row: McsMsgDTO) {
  logMsgId.value = row.id;
  logMsgTitle.value = row.title ?? '';
  logOpen.value = true;
}

/** Select 远程搜索过滤：兼容 ant-design-vue 的 option 类型 */
function filterOption(input: string, option: undefined | { label?: unknown }) {
  return String(option?.label ?? '')
    .toLowerCase()
    .includes(input.toLowerCase());
}

/** 新增/修改表单实例：抽屉底栏按钮通过它提交 */
const upsertRef = ref<InstanceType<typeof McsMsgUpsert>>();

/** 底栏保存：校验与提交由表单组件内部完成，成功后由其 emit success 关闭抽屉 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
  getMcsMsgStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getMcsPushTypeOptions().then((options) => {
    pushTypeOptions.value = options;
  });
  /** 规则列表反查（失败不阻塞列表展示） */
  getMcsRuleListApi({ limitSize: 300 })
    .then((list: McsRuleDTO[]) => {
      const map: Record<number, string> = {};
      const options: { label: string; value: number }[] = [];
      for (const item of list) {
        if (item.id) {
          const name = item.name ?? item.code ?? `#${item.id}`;
          map[item.id] = name;
          options.push({ label: `${name}（${item.code ?? ''}）`, value: item.id });
        }
      }
      ruleMap.value = map;
      ruleOptions.value = options;
    })
    .catch(() => {
      ruleMap.value = {};
      ruleOptions.value = [];
    });
  /** 收件人候选（拉前 100 条构建 ID -> 名称映射，失败不阻塞） */
  getUserPageApi({ page: 1, pageSize: 100 })
    .then((res) => {
      const map: Record<number, string> = {};
      for (const item of res.records ?? []) {
        map[item.id] = (item as UserDTO).nickName || (item as UserDTO).username || `用户#${item.id}`;
      }
      userMap.value = map;
    })
    .catch(() => {
      userMap.value = {};
    });
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="标题" name="titleLike">
          <Input
            v-model:value="queryForm.titleLike"
            allow-clear
            class="w-44"
            placeholder="消息标题模糊匹配"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="来源规则" name="mcsRuleId">
          <Select
            v-model:value="queryForm.mcsRuleId"
            allow-clear
            class="w-56"
            placeholder="选择消息规则"
            show-search
            :options="ruleOptions"
            :filter-option="filterOption"
          />
        </Form.Item>
        <Form.Item label="收件人 ID" name="userId">
          <Input
            v-model:value="queryForm.userId"
            allow-clear
            class="w-36"
            placeholder="用户 ID"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="业务类型" name="bizType">
          <Input v-model:value="queryForm.bizType" allow-clear class="w-36" placeholder="业务类型" />
        </Form.Item>
        <Form.Item label="业务单号" name="bizNo">
          <Input v-model:value="queryForm.bizNo" allow-clear class="w-44" placeholder="业务单号" />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <!-- 表头发送 -->
      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openCreate">发送消息</Button>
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
        :scroll="{ x: 1400 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'title'">
            <span :title="(record as McsMsgDTO).title || '-'">
              {{ (record as McsMsgDTO).title || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'user'">
            <span :title="userText((record as McsMsgDTO).userId)">
              {{ userText((record as McsMsgDTO).userId) }}
            </span>
          </template>
          <template v-if="column.key === 'mcsRuleId'">
            {{ ruleText(record as McsMsgDTO) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as McsMsgDTO).status)">
              {{ statusText((record as McsMsgDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'channels'">
            <div
              v-if="channelSummary(record as McsMsgDTO).length"
              class="flex flex-wrap gap-1"
            >
              <Tag
                v-for="(item, index) in channelSummary(record as McsMsgDTO)"
                :key="index"
                :color="logStatusColor(item.status)"
                :title="item.status"
              >
                {{ pushTypeText(item.type) }}
              </Tag>
            </div>
            <span v-else>-</span>
          </template>
          <template v-if="column.key === 'bizType'">
            {{ (record as McsMsgDTO).bizType || '-' }}
          </template>
          <template v-if="column.key === 'bizNo'">
            <span :title="(record as McsMsgDTO).bizNo || '-'">
              {{ (record as McsMsgDTO).bizNo || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as McsMsgDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button size="small" type="link" @click="openDetail(record as McsMsgDTO)">
                详情
              </Button>
              <Dropdown>
                <Button size="small" type="link">更多</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item key="logs" @click="openLogs(record as McsMsgDTO)">推送记录</Menu.Item>
                    <Menu.Item key="edit" @click="openEdit(record as McsMsgDTO)">修改</Menu.Item>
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
      title="消息记录详情"
      width="720px"
    >
      <McsMsgDetail :id="detailId" />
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
      :title="upsertId === undefined ? '发送消息' : '修改消息'"
      width="640px"
    >
      <McsMsgUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false">取消</Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">
            保存
          </Button>
        </Space>
      </template>
    </Drawer>

    <!-- 推送记录抽屉 -->
    <Drawer
      v-model:open="logOpen"
      placement="right"
      title="推送记录"
      width="720px"
    >
      <McsMsgLogList
        v-if="logOpen"
        :mcs-msg-id="logMsgId"
        :msg-title="logMsgTitle"
        embedded
      />
      <template #footer>
        <Space>
          <Button @click="logOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
