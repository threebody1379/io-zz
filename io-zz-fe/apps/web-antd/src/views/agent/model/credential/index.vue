<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  CredentialDTO,
  CredentialPageQuery,
  EnableStatus,
  VendorDTO,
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
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import { getCredentialPageApi, getVendorListApi } from '#/api';
import { formatDateTime } from '#/utils/time';

import CredentialChat from './chat.vue';
import CredentialDetail from './detail.vue';
import CredentialUpsert from './upsert.vue';
import CredentialModelPanel from '../model/index.vue';

const queryForm = reactive<{
  status?: EnableStatus;
  code?: string;
  nameLike?: string;
}>({
  status: undefined,
  code: undefined,
  nameLike: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<CredentialDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);

/** 厂商 ID → 名称 映射（用于表格/抽屉反查展示，查不到回落 -） */
const vendorMap = ref<Map<number, string>>(new Map());

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();

/** 模型管理抽屉 */
const modelOpen = ref(false);
const modelCredentialId = ref<number>();
const modelCredentialName = ref('');

/** 对话调试抽屉（凭证固定不可改，模型用户自选） */
const chatOpen = ref(false);
const chatCredential = ref<CredentialDTO>();

/** 厂商名称（derive 自 vendorMap），兜底回落 - */
function vendorName(id?: number) {
  if (id === undefined) {
    return '-';
  }
  return vendorMap.value.get(id) ?? '-';
}

/** 状态文案（ENABLE/DISABLE → 启用/禁用） */
function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

const columns: TableColumnsType = [
  {
    dataIndex: 'name',
    key: 'name',
    title: '凭证名称',
    width: 200,
    ellipsis: true,
  },
  { dataIndex: 'code', key: 'code', title: '凭证编码', width: 160 },
  {
    dataIndex: 'vendorId',
    key: 'vendorId',
    title: '所属厂商',
    width: 160,
  },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 380,
  },
];

async function loadData() {
  loading.value = true;
  try {
    const { status, code, nameLike } = queryForm;
    const params: CredentialPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (status) {
      params.status = status;
    }
    if (code) {
      params.code = code;
    }
    if (nameLike) {
      params.nameLike = nameLike;
    }
    const pageData = await getCredentialPageApi(params);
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
  queryForm.status = undefined;
  queryForm.code = undefined;
  queryForm.nameLike = undefined;
  handleSearch();
}

function handleTableChange(pagination: {
  current?: number;
  pageSize?: number;
}) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: CredentialDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: CredentialDTO) {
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

/** 打开模型管理抽屉 */
function openModels(row: CredentialDTO) {
  modelCredentialId.value = row.id;
  modelCredentialName.value = row.name ?? row.code ?? '';
  modelOpen.value = true;
}

/** 开始会话：凭证固定不可改，模型用户自选 */
function startSession(row: CredentialDTO) {
  chatCredential.value = row;
  chatOpen.value = true;
}

/** 新增/修改表单实例：抽屉底栏按钮通过它提交 */
const upsertRef = ref<InstanceType<typeof CredentialUpsert>>();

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
  // 加载厂商列表，构建 ID → 名称 映射用于表格/抽屉反查
  getVendorListApi({}).then((list) => {
    vendorMap.value = new Map(
      list
        .filter((item: VendorDTO) => item.id !== undefined)
        .map((item: VendorDTO) => [item.id as number, item.name ?? item.code ?? '']),
    );
  });
  // 状态选项：复用通用启用/禁用字典
  statusOptions.value = [
    { code: 'ENABLE', name: '启用' },
    { code: 'DISABLE', name: '禁用' },
  ];
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form
        class="mb-4 flex flex-wrap gap-3"
        layout="inline"
        :model="queryForm"
      >
        <Form.Item label="名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-44"
            placeholder="凭证名称模糊匹配"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-44"
            placeholder="凭证编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-36"
            placeholder="请选择状态"
            :options="
              statusOptions.map((item) => ({
                label: item.name,
                value: item.code,
              }))
            "
            @change="handleSearch"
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
        <Button type="primary" @click="openCreate">新增凭证</Button>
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
          <template v-if="column.key === 'vendorId'">
            {{ vendorName((record as CredentialDTO).vendorId) }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag
              :color="
                (record as CredentialDTO).status === 'ENABLE'
                  ? 'success'
                  : 'default'
              "
            >
              {{ statusText((record as CredentialDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as CredentialDTO).createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as CredentialDTO).modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button
                size="small"
                type="link"
                @click="openDetail(record as CredentialDTO)"
              >
                详情
              </Button>
              <Dropdown>
                <Button size="small" type="link">更多</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item key="edit" @click="openEdit(record as CredentialDTO)">修改</Menu.Item>
                    <Menu.Item key="models" @click="openModels(record as CredentialDTO)">
                      模型管理
                    </Menu.Item>
                    <Menu.Item key="session" @click="startSession(record as CredentialDTO)">
                      开始会话
                    </Menu.Item>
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
      title="凭证详情"
      width="720px"
    >
      <CredentialDetail :id="detailId" />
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
      :title="upsertId === undefined ? '新增凭证' : '修改凭证'"
      width="520px"
    >
      <CredentialUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="handleUpsertCancel"
            >取消</Button
          >
          <Button
            :loading="!!upsertRef?.saving"
            type="primary"
            @click="handleUpsertSave"
          >
            保存
          </Button>
        </Space>
      </template>
    </Drawer>

    <!-- 模型管理（侧边栏） -->
    <Drawer
      v-model:open="modelOpen"
      placement="right"
      :title="`模型管理 · ${modelCredentialName}`"
      width="820px"
    >
      <CredentialModelPanel
        v-if="modelOpen"
        :credential-id="modelCredentialId"
        embedded
      />
      <template #footer>
        <Space>
          <Button @click="modelOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>

    <!-- 对话调试（凭证固定不可改，模型用户自选） -->
    <Drawer
      v-model:open="chatOpen"
      placement="right"
      title="对话调试"
      width="760px"
    >
      <CredentialChat
        v-if="chatOpen"
        :credential-id="chatCredential?.id"
        :credential-code="chatCredential?.code ?? ''"
        :title="chatCredential?.name"
      />
      <template #footer>
        <Space>
          <Button @click="chatOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
