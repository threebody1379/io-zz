<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  GenderType,
  MdmOrgTreeNode,
  MdmPostDTO,
  PersonDTO,
  PersonPageQuery,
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
  TreeSelect,
} from 'ant-design-vue';

import {
  getMdmOrgTreeApi,
  getMdmPostListApi,
  getPersonGenderOptions,
  getPersonPageApi,
  getPersonStatusOptions,
} from '#/api';
import QueryCard from '#/components/list-page/QueryCard.vue';
import TableCard from '#/components/list-page/TableCard.vue';
import { formatDateTime } from '#/utils/time';

import PersonDetail from './detail.vue';
import PersonUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  code?: string;
  gender?: GenderType;
  keyword?: string;
  orgIds?: number[];
  postIds?: number[];
  status?: EnableStatus;
}>({
  code: undefined,
  gender: undefined,
  keyword: undefined,
  orgIds: undefined,
  postIds: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<PersonDTO[]>([]);
const total = ref(0);

const genderOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
/** 组织树（TreeSelect 候选） */
const orgTree = ref<MdmOrgTreeNode[]>([]);
/** 岗位下拉候选 */
const postOptions = ref<MdmPostDTO[]>([]);

/** 详情抽屉 */
const detailOpen = ref(false);
const detailId = ref<number>();
const detailKey = ref(0);

/** 新增/修改抽屉 */
const upsertOpen = ref(false);
const upsertId = ref<number>();
const upsertRef = ref<InstanceType<typeof PersonUpsert>>();

const columns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: '人员编码', width: 150 },
  { dataIndex: 'name', key: 'name', title: '姓名', width: 120 },
  { dataIndex: 'gender', key: 'gender', title: '性别', width: 80 },
  { dataIndex: 'mobile', key: 'mobile', title: '手机号', width: 150 },
  { dataIndex: 'orgs', key: 'orgs', title: '所属组织', width: 170 },
  { dataIndex: 'posts', key: 'posts', title: '岗位', width: 150 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 170 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 130 },
];

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

/** 组织树 → TreeSelect 数据 */
function toTreeSelectData(nodes: MdmOrgTreeNode[]): any[] {
  return nodes.map((node) => ({
    title: node.name,
    value: node.id,
    disabled: node.status === 'DISABLE',
    children: node.children?.length ? toTreeSelectData(node.children) : undefined,
  }));
}

/** 加载列表（只传有值字段） */
async function loadData() {
  loading.value = true;
  try {
    const params: PersonPageQuery = {
      page: pager.current,
      pageSize: pager.pageSize,
    };
    if (queryForm.keyword?.trim()) params.keyword = queryForm.keyword.trim();
    if (queryForm.code?.trim()) params.code = queryForm.code.trim();
    if (queryForm.gender) params.gender = queryForm.gender;
    if (queryForm.orgIds?.length) params.orgIds = queryForm.orgIds;
    if (queryForm.postIds?.length) params.postIds = queryForm.postIds;
    if (queryForm.status) params.status = queryForm.status;
    const pageData = await getPersonPageApi(params);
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
  queryForm.keyword = undefined;
  queryForm.code = undefined;
  queryForm.gender = undefined;
  queryForm.orgIds = undefined;
  queryForm.postIds = undefined;
  queryForm.status = undefined;
  handleSearch();
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pager.current = pagination.current ?? 1;
  pager.pageSize = pagination.pageSize ?? 10;
  loadData();
}

function openDetail(row: PersonDTO) {
  detailId.value = row.id;
  detailKey.value += 1;
  detailOpen.value = true;
}

function openCreate() {
  upsertId.value = undefined;
  upsertOpen.value = true;
}

function openEdit(row: PersonDTO) {
  upsertId.value = row.id;
  upsertOpen.value = true;
}

function goEditFromDetail() {
  const id = detailId.value;
  if (id === undefined) return;
  detailOpen.value = false;
  upsertId.value = id;
  upsertOpen.value = true;
}

async function handleUpsertSave() {
  await upsertRef.value?.submit();
}

function handleUpsertSuccess() {
  upsertOpen.value = false;
  loadData();
}

onMounted(() => {
  loadData();
  getPersonGenderOptions().then((options) => {
    genderOptions.value = options;
  });
  getPersonStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getMdmOrgTreeApi({ limitSize: 2000 })
    .then((tree) => {
      orgTree.value = tree ?? [];
    })
    .catch(() => {
      orgTree.value = [];
    });
  getMdmPostListApi({ status: 'ENABLE', limitSize: 2000 })
    .then((posts) => {
      postOptions.value = posts ?? [];
    })
    .catch(() => {
      postOptions.value = [];
    });
});
</script>

<template>
  <Page>
    <QueryCard :model="queryForm" @reset="handleReset" @search="handleSearch">
      <template #tip>
        <span class="text-xs text-muted-foreground">
          人员主档仅维护基本信息，暂不与 iam 用户打通；手机号 / 邮箱 / 证件号加密存储。
        </span>
      </template>
      <Form.Item label="关键字" name="keyword">
        <Input
          v-model:value="queryForm.keyword"
          allow-clear
          class="w-48"
          placeholder="编码 / 姓名模糊匹配"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="人员编码" name="code">
        <Input
          v-model:value="queryForm.code"
          allow-clear
          class="w-40"
          placeholder="请输入人员编码"
          @press-enter="handleSearch"
        />
      </Form.Item>
      <Form.Item label="性别" name="gender">
        <Select
          v-model:value="queryForm.gender"
          allow-clear
          class="w-28"
          placeholder="请选择性别"
          :options="genderOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="所属组织" name="orgIds">
        <TreeSelect
          v-model:value="queryForm.orgIds"
          allow-clear
          multiple
          class="w-56"
          placeholder="可多选组织"
          tree-default-expand-all
          :tree-data="toTreeSelectData(orgTree)"
        />
      </Form.Item>
      <Form.Item label="岗位" name="postIds">
        <Select
          v-model:value="queryForm.postIds"
          allow-clear
          mode="multiple"
          class="w-52"
          placeholder="可多选岗位"
          :options="
            postOptions.map((item) => ({ label: item.name, value: item.id }))
          "
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="queryForm.status"
          allow-clear
          class="w-28"
          placeholder="请选择状态"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
    </QueryCard>

    <TableCard>
      <template #actions>
        <Button type="primary" @click="openCreate">新增人员</Button>
      </template>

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
          <template v-if="column.key === 'gender'">
            {{ optionText(genderOptions, record.gender) }}
          </template>
          <template v-if="column.key === 'mobile'">
            {{ record.mobile || '-' }}
          </template>
          <template v-if="column.key === 'orgs'">
            {{ (record.orgs || []).map((item: any) => item.name).join('、') || '-' }}
          </template>
          <template v-if="column.key === 'posts'">
            {{ (record.posts || []).map((item: any) => item.name).join('、') || '-' }}
          </template>
          <template v-if="column.key === 'status'">
            <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
              {{ optionText(statusOptions, record.status) }}
            </Tag>
          </template>
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as PersonDTO)">
                详情
              </Button>
              <Button size="small" type="link" @click="openEdit(record as PersonDTO)">
                修改
              </Button>
            </Space>
          </template>
        </template>
      </Table>
    </TableCard>

    <Drawer
      v-model:open="detailOpen"
      placement="right"
      title="人员详情"
      width="640px"
    >
      <PersonDetail :key="detailKey" :id="detailId" />
      <template #footer>
        <Space>
          <Button @click="detailOpen = false">关闭</Button>
          <Button type="primary" @click="goEditFromDetail">修改</Button>
        </Space>
      </template>
    </Drawer>

    <Drawer
      v-model:open="upsertOpen"
      destroy-on-close
      placement="right"
      :title="upsertId === undefined ? '新增人员' : '修改人员'"
      width="720px"
    >
      <PersonUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        @success="handleUpsertSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!upsertRef?.saving" @click="upsertOpen = false">取消</Button>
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
  </Page>
</template>
