<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { DataNode } from 'ant-design-vue/es/tree';

import type {
  EnableStatus,
  GenderType,
  MdmOrgTreeNode,
  MdmPostDTO,
  PersonDTO,
  PersonPageQuery,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref } from 'vue';

import {
  Button,
  Card,
  Col,
  Drawer,
  Form,
  Input,
  Row,
  Select,
  Space,
  Spin,
  Table,
  Tag,
  Tree,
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
  postIds?: number[];
  status?: EnableStatus;
}>({
  code: undefined,
  gender: undefined,
  keyword: undefined,
  postIds: undefined,
  status: undefined,
});

/** 分页状态（手动维护） */
const pager = reactive({ current: 1, pageSize: 10 });

const loading = ref(false);
const records = ref<PersonDTO[]>([]);
const total = ref(0);

/** ---------- 左侧组织机构树 ---------- */
const orgLoading = ref(false);
const orgTree = ref<MdmOrgTreeNode[]>([]);
/** 展开的节点 ID（默认全部展开） */
const expandedOrgKeys = ref<number[]>([]);
/** 当前选中的机构 ID，undefined 表示查看全部人员 */
const selectedOrgId = ref<number>();
/** 当前选中机构名称（卡片 extra 展示用） */
const selectedOrgName = ref<string>();
/** 组织树 → AntD Tree 数据（显式 key/title，避免类型不匹配） */
const orgTreeData = computed<DataNode[]>(() => {
  const convert = (nodes: MdmOrgTreeNode[]): DataNode[] =>
    nodes.map((node) => ({
      key: node.id,
      title: node.name,
      disabled: node.status === 'DISABLE',
      children: convert(node.children ?? []),
    }));
  return convert(orgTree.value);
});

const genderOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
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

/** 收集子树所有节点 ID（含自身） */
function collectIds(nodes: MdmOrgTreeNode[]): number[] {
  const ids: number[] = [];
  const walk = (list: MdmOrgTreeNode[]) => {
    list.forEach((node) => {
      ids.push(node.id);
      walk(node.children ?? []);
    });
  };
  walk(nodes);
  return ids;
}

/** 按 ID 查找机构节点 */
function findOrgNode(
  nodes: MdmOrgTreeNode[],
  id: number,
): MdmOrgTreeNode | undefined {
  for (const node of nodes) {
    if (node.id === id) return node;
    const found = findOrgNode(node.children ?? [], id);
    if (found) return found;
  }
  return undefined;
}

/** 加载左侧机构树 */
async function loadOrgTree() {
  orgLoading.value = true;
  try {
    orgTree.value = (await getMdmOrgTreeApi({ limitSize: 2000 })) ?? [];
    expandedOrgKeys.value = collectIds(orgTree.value);
  } catch {
    orgTree.value = [];
  } finally {
    orgLoading.value = false;
  }
}

/** 展开/收起变化 */
function handleOrgExpand(keys: readonly (number | string)[]) {
  expandedOrgKeys.value = keys.map(Number);
}

/** 点击机构树节点：选中则按该机构过滤，再次点击取消则回到全部人员 */
function handleOrgSelect(keys: (number | string)[]) {
  selectOrg(keys.length > 0 ? Number(keys[0]) : undefined);
}

/** 切换过滤机构（undefined 表示全部人员） */
async function selectOrg(id?: number) {
  selectedOrgId.value = id;
  selectedOrgName.value =
    id === undefined ? undefined : (findOrgNode(orgTree.value, id)?.name ?? '');
  pager.current = 1;
  await loadData();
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
    if (queryForm.postIds?.length) params.postIds = queryForm.postIds;
    if (queryForm.status) params.status = queryForm.status;
    // 机构树选中节点后，按该机构及其下级机构过滤（orgIds 任一匹配取并集）
    if (selectedOrgId.value !== undefined) {
      const node = findOrgNode(orgTree.value, selectedOrgId.value);
      params.orgIds = node ? collectIds([node]) : [selectedOrgId.value];
    }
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
  loadOrgTree();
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
  <div class="h-full p-4">
    <Row :gutter="16" class="h-full">
      <!-- 左侧组织机构树 -->
      <Col :span="6" class="h-full">
        <Card class="h-full" title="组织机构">
          <template #extra>
            <Button
              v-if="selectedOrgId !== undefined"
              size="small"
              type="link"
              @click="selectOrg(undefined)"
            >
              查看全部
            </Button>
          </template>
          <Spin :spinning="orgLoading">
            <Tree
              v-if="orgTreeData.length"
              :block-node="true"
              :expanded-keys="expandedOrgKeys"
              :selected-keys="selectedOrgId === undefined ? [] : [selectedOrgId]"
              :tree-data="orgTreeData"
              @expand="handleOrgExpand"
              @select="handleOrgSelect"
            />
          </Spin>
        </Card>
      </Col>

      <!-- 右侧人员列表 -->
      <Col :span="18" class="h-full">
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
          <template #extra>
            <span class="text-text-tertiary">
              当前范围：
              {{
                selectedOrgId === undefined
                  ? '全部人员'
                  : (selectedOrgName ?? '-')
              }}
            </span>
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
            :scroll="{ x: 1210 }"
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
      </Col>
    </Row>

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
  </div>
</template>
