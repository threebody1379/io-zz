<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  McsRuleDTO,
  McsRulePageQuery,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Card, Drawer, Form, Input, Select, Space, Table, Tag } from 'ant-design-vue';

import {
  getMcsPushTypeOptions,
  getMcsRulePageApi,
  getMcsRuleStatusOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import McsRuleDetail from './detail.vue';
import McsRuleUpsert from './upsert.vue';

const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  status?: EnableStatus;
}>({
  nameLike: undefined,
  code: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<McsRuleDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);
const pushTypeOptions = ref<WebOption[]>([]);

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

function statusText(status?: EnableStatus) {
  if (!status) {
    return '-';
  }
  return statusMap.value[status] ?? status;
}

function statusColor(status?: EnableStatus) {
  return status === 'ENABLE' ? 'success' : 'error';
}

function channelName(type?: string) {
  if (!type) {
    return '-';
  }
  return pushTypeMap.value[type] ?? type;
}

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();

const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '规则名称', width: 160 },
  { dataIndex: 'code', key: 'code', title: '规则编码', width: 160 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'title', key: 'title', title: '标题模板', width: 220, ellipsis: true },
  { dataIndex: 'channels', key: 'channels', title: '推送渠道', width: 220 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 150 },
];

async function loadData() {
  loading.value = true;
  try {
    const { nameLike, code, status } = queryForm;
    const params: McsRulePageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (code) {
      params.code = code;
    }
    if (status) {
      params.status = status;
    }
    const pageData = await getMcsRulePageApi(params);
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
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: McsRuleDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: McsRuleDTO) {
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

/** 新增/修改表单实例：抽屉底栏按钮通过它提交 */
const upsertRef = ref<InstanceType<typeof McsRuleUpsert>>();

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
  getMcsRuleStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getMcsPushTypeOptions().then((options) => {
    pushTypeOptions.value = options;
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
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-36"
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
        :scroll="{ x: 1300 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'status'">
            <Tag :color="statusColor((record as McsRuleDTO).status)">
              {{ statusText((record as McsRuleDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'title'">
            <span :title="(record as McsRuleDTO).title || '-'">
              {{ (record as McsRuleDTO).title || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'channels'">
            <div v-if="(record as McsRuleDTO).items?.length" class="flex flex-wrap gap-1">
              <Tag
                v-for="(item, index) in (record as McsRuleDTO).items ?? []"
                :key="index"
                :color="item.status === 'ENABLE' ? 'processing' : 'default'"
                :title="item.status === 'ENABLE' ? '渠道已启用' : '渠道已停用'"
              >
                {{ channelName(item.pushType) }}
                <template v-if="item.status !== 'ENABLE'">（停用）</template>
              </Tag>
            </div>
            <span v-else>-</span>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as McsRuleDTO).createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button size="small" type="link" @click="openDetail(record as McsRuleDTO)">
                详情
              </Button>
              <Button size="small" type="link" @click="openEdit(record as McsRuleDTO)">
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="消息推送规则详情"
      width="720px"
    >
      <McsRuleDetail :id="detailId" />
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
      width="640px"
    >
      <McsRuleUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <!-- 底栏固定：表单内容滚动时按钮始终可见 -->
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false">取消</Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">
            保存
          </Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
