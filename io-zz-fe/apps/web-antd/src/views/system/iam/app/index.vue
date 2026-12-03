<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AppDTO,
  AppLoginType,
  AppPageQuery,
  AppDomainType,
  EnableStatus,
  WebOption,
} from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Drawer,
  Form,
  Input,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getAppLoginTypeOptions,
  getAppPageApi,
  getAppStatusOptions,
  getAppDomainTypeOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import AppDetail from './detail.vue';
import AppUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  domainType?: AppDomainType;
  nameLike?: string;
  status?: EnableStatus;
}>({
  domainType: undefined,
  code: undefined,
  nameLike: undefined,
  status: undefined,
});

/** 分页状态 */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<AppDTO[]>([]);
const total = ref(0);

/** 登录方式/状态下拉选项 */
const loginTypeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const appDomainTypeOptions = ref<WebOption[]>([]);

/** ---------- 详情抽屉 ---------- */
const detailOpen = ref(false);
const detailId = ref<number>();

/** ---------- 新增/修改抽屉 ---------- */
const upsertOpen = ref(false);
/** 编辑时的应用 ID，undefined 表示新增 */
const upsertId = ref<number>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '应用编码', width: 110, ellipsis: true },
  { dataIndex: 'name', key: 'name', title: '应用名称', width: 150, ellipsis: true },
  { dataIndex: 'domainType', key: 'domainType', title: '领域类型', width: 100 },
  {
    dataIndex: 'allowLoginTypes',
    key: 'allowLoginTypes',
    title: '允许登录方式',
    width: 220,
  },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 100, ellipsis: true },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 170 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 170 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 120,
  },
];

/** 应用状态 → 文本 */
function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-'
  );
}

/** 允许登录方式 → tag 数组（空数组表示不限制） */
function loginTypeTags(types?: AppLoginType[]) {
  if (!types?.length) {
    return [];
  }
  return types.map((type) => ({
    code: type,
    text:
      loginTypeOptions.value.find((item) => item.code === type)?.name ?? type,
  }));
}

/** 加载应用列表 */
async function loadData() {
  loading.value = true;
  try {
    const { code, nameLike, status } = queryForm;
    // iam-server 空字符串会触发参数校验失败，仅传有值字段；
    // code 精确匹配（EQ），名称模糊匹配传 nameLike（LIKE）
    const params: AppPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (code) {
      params.code = code;
    }
    if (nameLike) {
      params.nameLike = nameLike;
    }
    if (status) {
      params.status = status;
    }

    const pageData = await getAppPageApi(params);
    records.value = pageData.records ?? [];
    total.value = pageData.total ?? 0;
  } finally {
    loading.value = false;
  }
}

/** 查询 */
function handleSearch() {
  pager.current = 1;
  loadData();
}

/** 重置 */
function handleReset() {
  queryForm.code = undefined;
  queryForm.nameLike = undefined;
  queryForm.status = undefined;
  handleSearch();
}

/** 分页变化 */
function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

/** 打开详情抽屉 */
function openDetail(row: AppDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 打开新增抽屉 */
function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

/** 打开修改抽屉 */
function openEdit(row: AppDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 从详情抽屉发起修改 */
function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) {
    return;
  }
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

/** 新增/修改成功：关闭抽屉并刷新列表 */
/** 新增/修改表单实例：抽屉底栏按钮通过它提交 */
const upsertRef = ref<InstanceType<typeof AppUpsert>>();

/** 底栏保存：校验与提交由表单组件内部完成，成功后由其 emit success 关闭抽屉 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

/** 取消：仅关闭抽屉 */
function handleUpsertCancel() {
  upsertOpen.value = false;
}

onMounted(() => {
  loadData();
  // 登录方式/状态字典走 web-options 缓存，内部含内置兜底，不会抛错
  getAppLoginTypeOptions().then((options) => {
    loginTypeOptions.value = options;
  });
  getAppStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getAppDomainTypeOptions().then((options) => {
    appDomainTypeOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <Form.Item label="应用编码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-44"
          placeholder="请输入应用编码（精确）"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="应用名称" name="nameLike">
        <Input
          v-model:value="queryForm.nameLike"
          allow-clear
          class="w-48"
          placeholder="请输入应用名称"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="领域类型" name="domainType">
        <Select
          v-model:value="queryForm.domainType"
          allow-clear
          class="w-36"
          placeholder="请选择领域类型"
          :options="appDomainTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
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
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增应用</Button>
      </template>

      <!-- 数据表格 -->
      <Table
        :columns="columns"
        :data-source="records"
        :loading="loading"
        :scroll="{ x: 'max-content' }"
        :pagination="{
          current: pager.current,
          pageSize: pager.pageSize,
          showSizeChanger: true,
          showTotal: (t: number) => `共 ${t} 条`,
          total,
        }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'domainType'">
            {{ appDomainTypeOptions.find((item) => item.code === record.domainType)?.name ?? record.domainType ?? '-' }}
          </template>
          <template v-if="column.key === 'allowLoginTypes'">
            <template v-if="loginTypeTags(record.allowLoginTypes).length">
              <Space :size="4" wrap>
                <Tag
                  v-for="item in loginTypeTags(record.allowLoginTypes)"
                  :key="item.code"
                  color="processing"
                >
                  {{ item.text }}
                </Tag>
              </Space>
            </template>
            <span v-else class="text-text-tertiary">不限制</span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime(record.modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button
                size="small"
                type="link"
                @click="openDetail(record as AppDTO)"
              >
                详情
              </Button>
              <Button
                size="small"
                type="link"
                @click="openEdit(record as AppDTO)"
              >
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <!-- 详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="应用详情"
      width="600px"
    >
      <AppDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

    <!-- 新增/修改抽屉：加宽以容纳「各端发布项」整行（平台/版本/状态/删除），避免换行 -->
    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      :title="upsertId === undefined ? '新增应用' : '修改应用'"
      width="720px"
    >
      <AppUpsert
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
  </Page>
</template>
