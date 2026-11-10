<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AgreementDTO,
  AgreementPageQuery,
  AgreementScene,
  EnableStatus,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Drawer,
  Form,
  Input,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getAgreementFeatureOptions,
  getAgreementPageApi,
  getAgreementSceneOptions,
  getAgreementStatusOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

import AgreementDetail from './detail.vue';
import SignRecord from './sign-record.vue';
import AgreementUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  nameLike?: string;
  scene?: AgreementScene;
  status?: EnableStatus;
}>({
  code: undefined,
  nameLike: undefined,
  scene: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<AgreementDTO[]>([]);
const total = ref(0);

/** 字典选项 */
const sceneOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();

/** 签署记录抽屉（按列表行对应的协议查看） */
const signRecordOpen = ref(false);
const signRecordAgreementId = ref<number>();
const signRecordAgreementName = ref<string>();
const signRecordTitle = computed(() =>
  signRecordAgreementName.value
    ? `${signRecordAgreementName.value} - 签署记录`
    : '签署记录',
);

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof AgreementUpsert>>();

/** 列表列定义 */
const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '协议编码', width: 130 },
  { dataIndex: 'name', key: 'name', title: '协议名称', width: 180 },
  { dataIndex: 'version', key: 'version', title: '版本', width: 100 },
  { dataIndex: 'scene', key: 'scene', title: '适用场景', width: 110 },
  { dataIndex: 'features', key: 'features', title: '协议特性', width: 190 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 100 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 230 },
];

function sceneText(scene?: AgreementScene | null) {
  if (!scene) return '全场景通用';
  return sceneOptions.value.find((item) => item.code === scene)?.name ?? scene;
}

function featureText(code: string) {
  return featureOptions.value.find((item) => item.code === code)?.name ?? code;
}

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const { code, nameLike, scene, status } = queryForm;
    const params: AgreementPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (code) params.code = code;
    if (nameLike) params.nameLike = nameLike;
    if (scene) params.scene = scene;
    if (status) params.status = status;
    const pageData = await getAgreementPageApi(params);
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
  queryForm.scene = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: AgreementDTO) {
  detailId.value = row.id;
  detailOpen.value = true;
}

function openSignRecord(row: AgreementDTO) {
  signRecordAgreementId.value = row.id;
  signRecordAgreementName.value = `${row.name}（${row.version}）`;
  signRecordOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: AgreementDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

/** 从详情发起修改 */
function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) return;
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

/** 底栏保存：校验与提交由表单组件内部完成 */
async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
  getAgreementSceneOptions().then((options) => {
    sceneOptions.value = options;
  });
  getAgreementFeatureOptions().then((options) => {
    featureOptions.value = options;
  });
  getAgreementStatusOptions().then((options) => {
    statusOptions.value = options;
  });
});
</script>

<template>
  <Page>
    <Card>
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="协议编码" name="code">
          <Input
            v-model:value="queryForm.code"
            allow-clear
            class="w-44"
            placeholder="请输入协议编码（精确）"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="协议名称" name="nameLike">
          <Input
            v-model:value="queryForm.nameLike"
            allow-clear
            class="w-44"
            placeholder="请输入协议名称"
            @press-enter="handleSearch"
          />
        </Form.Item>
        <Form.Item label="场景" name="scene">
          <Select
            v-model:value="queryForm.scene"
            allow-clear
            class="w-36"
            placeholder="请选择场景"
            :options="sceneOptions.map((item) => ({ label: item.name, value: item.code }))"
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
        <Form.Item>
          <Space>
            <Button type="primary" @click="handleSearch">查询</Button>
            <Button @click="handleReset">重置</Button>
          </Space>
        </Form.Item>
      </Form>

      <div class="mb-3 flex justify-end">
        <Button type="primary" @click="openCreate">新增协议</Button>
      </div>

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
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'scene'">
            {{ sceneText((record as AgreementDTO).scene) }}
          </template>
          <template v-if="column.key === 'features'">
            <Space v-if="(record as AgreementDTO).features?.length" size="small" wrap>
              <Tag
                v-for="item in (record as AgreementDTO).features"
                :key="item"
                color="processing"
              >
                {{ featureText(item) }}
              </Tag>
            </Space>
            <span v-else>-</span>
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space size="small">
              <Button size="small" type="link" @click="openDetail(record as AgreementDTO)">详情</Button>
              <Button size="small" type="link" @click="openSignRecord(record as AgreementDTO)">
                查看签署记录
              </Button>
              <Button size="small" type="link" @click="openEdit(record as AgreementDTO)">修改</Button>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <Drawer v-model:open="signRecordOpen" placement="right" :title="signRecordTitle" width="1000px">
      <SignRecord v-if="signRecordOpen" :agreement-id="signRecordAgreementId" />
      <template #footer>
        <Button @click="signRecordOpen = false">关闭</Button>
      </template>
    </Drawer>

    <Drawer v-model:open="detailOpen" placement="right" title="协议详情" width="720px">
      <AgreementDetail :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      placement="right"
      :title="upsertId === undefined ? '新增协议' : '修改协议'"
      width="780px"
    >
      <AgreementUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false">取消</Button>
          <Button :loading="!!upsertRef?.saving" type="primary" @click="handleUpsertSave">保存</Button>
        </Space>
      </template>
    </Drawer>
  </Page>
</template>
