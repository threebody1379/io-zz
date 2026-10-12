<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { EnableStatus, SkillDTO, SkillPageQuery, WebOption } from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Button, Card, Drawer, Dropdown, Form, Input, Menu, Select, Space, Table, Tag, message } from 'ant-design-vue';

import {
  downloadSkillApi,
  getSkillPageApi,
  getSkillWebOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import SkillBinding from './binding.vue';
import SkillDetail from './detail.vue';
import SkillUpsert from './upsert.vue';
import SkillUpload from './upload.vue';

const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  status?: EnableStatus;
}>({
  code: undefined,
  nameLike: undefined,
  status: undefined,
});

const pager = reactive({ current: 1, pageSize: 10 });
const loading = ref(false);
const records = ref<SkillDTO[]>([]);
const total = ref(0);

const statusOptions = ref<WebOption[]>([]);

const detailOpen = ref(false);
const detailId = ref<number>();
const upsertOpen = ref(false);
const upsertId = ref<number>();
const uploadOpen = ref(false);
const uploadId = ref<number>();

/** 绑定工具抽屉 */
const bindingOpen = ref(false);
const bindingSkillId = ref<number>();
const bindingSkillName = ref('');

/** 状态文案（ENABLE/DISABLE → 启用/禁用） */
function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '技能名称', width: 200, ellipsis: true },
  { dataIndex: 'code', key: 'code', title: '技能编码', width: 180, ellipsis: true },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'filename', key: 'filename', title: '文件名', width: 240, ellipsis: true },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 240,
  },
];

async function loadData() {
  loading.value = true;
  try {
    const { code, nameLike, status } = queryForm;
    const params: SkillPageQuery = {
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
    const pageData = await getSkillPageApi(params);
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
  queryForm.nameLike = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: SkillDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openEdit(row: SkillDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function openUpload(row?: SkillDTO) {
  uploadId.value = row?.id;
  uploadOpen.value = true;
}

/** 打开绑定工具抽屉 */
function openBinding(row: SkillDTO) {
  bindingSkillId.value = row.id;
  bindingSkillName.value = row.name ?? row.code ?? '';
  bindingOpen.value = true;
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
const upsertRef = ref<InstanceType<typeof SkillUpsert>>();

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

/** 上传表单实例 */
const uploadRef = ref<InstanceType<typeof SkillUpload>>();

async function handleUploadSave() {
  await uploadRef.value?.submit();
}

function handleUploadSuccess() {
  uploadOpen.value = false;
  loadData();
}

function handleUploadCancel() {
  uploadOpen.value = false;
}

const downloadingId = ref<number>();

async function handleDownload(row: SkillDTO) {
  if (!row.uri) {
    message.warning('该技能尚未关联资源包，无法下载');
    return;
  }
  downloadingId.value = row.id;
  try {
    await downloadSkillApi(row.id);
  } catch {
    message.error('下载失败');
  } finally {
    downloadingId.value = undefined;
  }
}

onMounted(() => {
  loadData();
  getSkillWebOptions().then((options) => {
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
            placeholder="技能名称模糊匹配"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-44"
            placeholder="技能编码"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="状态" name="status">
          <Select
            v-model:value="queryForm.status"
            allow-clear
            class="w-36"
            placeholder="请选择状态"
            :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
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

      <!-- 表头操作 -->
      <div class="mb-3 flex justify-end gap-2">
        <Button type="primary" @click="openUpload()">上传技能</Button>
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
        :scroll="{ x: 1240 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'status'">
            <Tag :color="(record as SkillDTO).status === 'ENABLE' ? 'success' : 'default'">
              {{ statusText((record as SkillDTO).status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'filename'">
            <span :title="(record as SkillDTO).filename || '-'">
              {{ (record as SkillDTO).filename || '-' }}
            </span>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime((record as SkillDTO).createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime((record as SkillDTO).modifyTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as SkillDTO)">
                详情
              </Button>
              <Dropdown>
                <Button size="small" type="link">更多</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item key="edit" @click="openEdit(record as SkillDTO)">修改</Menu.Item>
                    <Menu.Item key="binding" @click="openBinding(record as SkillDTO)">
                      绑定工具
                    </Menu.Item>
                    <Menu.Item key="upload" @click="openUpload(record as SkillDTO)">
                      更新资源包
                    </Menu.Item>
                    <Menu.Item
                      :disabled="!(record as SkillDTO).uri"
                      key="download"
                      @click="handleDownload(record as SkillDTO)"
                    >
                      下载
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
    <Drawer v-model:open="detailOpen" placement="right" title="技能详情" width="720px">
      <SkillDetail v-if="detailOpen" :id="detailId!" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

    <!-- 修改抽屉 -->
    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      title="修改技能"
      width="520px"
    >
      <SkillUpsert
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

    <!-- 上传技能抽屉 -->
    <Drawer
      v-model:open="uploadOpen"
      placement="right"
      :title="uploadId === undefined ? '上传技能' : '更新资源包'"
      width="520px"
    >
      <SkillUpload
        v-if="uploadOpen"
        ref="uploadRef"
        :id="uploadId"
        @success="handleUploadSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!uploadRef?.saving" @click="handleUploadCancel">取消</Button>
          <Button :loading="!!uploadRef?.saving" type="primary" @click="handleUploadSave">
            上传
          </Button>
        </Space>
      </template>
    </Drawer>

    <!-- 绑定工具抽屉 -->
    <Drawer
      v-model:open="bindingOpen"
      placement="right"
      :title="`绑定工具 · ${bindingSkillName}`"
      width="720px"
    >
      <SkillBinding v-if="bindingOpen" :skill-id="bindingSkillId" />
      <template #footer>
        <Space>
          <Button @click="bindingOpen = false">关闭</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
