<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { EnableStatus, OrgTreeNode, OrgTreeQuery } from '#/api';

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
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import { ENABLE_STATUS_OPTIONS, getOrgListApi, getOrgTreeApi } from '#/api';
import { formatDateTime } from '#/utils/time';

import OrgDetail from './detail.vue';
import OrgUpsert from './upsert.vue';

/** 查询表单 */
const queryForm = reactive<{
  name?: string;
}>({
  name: undefined,
});

const loading = ref(false);
const records = ref<OrgTreeNode[]>([]);

/** 展开的行（默认全部展开） */
const expandedRowKeys = ref<number[]>([]);

/** ---------- 详情抽屉 ---------- */
const detailOpen = ref(false);
const detailId = ref<number>();

/** ---------- 新增/修改抽屉 ---------- */
const upsertOpen = ref(false);
/** 编辑时的部门 ID，undefined 表示新增 */
const upsertId = ref<number>();
/** 新增下级部门时预设的上级部门 ID */
const presetParentId = ref<number>();

/** 列表列定义（树形表格，首列为部门名称） */
const columns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '部门名称', minWidth: 220 },
  { dataIndex: 'code', key: 'code', title: '部门编码', width: 140 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 80 },
  { dataIndex: 'creator', key: 'creator', title: '创建人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '创建时间', width: 180 },
  { dataIndex: 'modifyTime', key: 'modifyTime', title: '修改时间', width: 180 },
  { dataIndex: 'operation', key: 'operation', title: '操作', fixed: 'right', width: 190 },
];

/** 部门状态 → 文本（org 无 web-options，用 EnableEnum 内置字典） */
function statusText(status?: EnableStatus) {
  return (
    ENABLE_STATUS_OPTIONS.find((item) => item.code === status)?.name ?? status ?? '-'
  );
}

/** 收集整棵树的所有节点 ID */
function collectIds(nodes: OrgTreeNode[]): number[] {
  const ids: number[] = [];
  const walk = (list: OrgTreeNode[]) => {
    list.forEach((node) => {
      ids.push(node.id);
      walk(node.children ?? []);
    });
  };
  walk(nodes);
  return ids;
}

/** 加载部门树 */
async function loadData() {
  loading.value = true;
  try {
    // uc-server 空字符串会触发参数校验失败，仅传有值字段
    const params: OrgTreeQuery = {};
    if (queryForm.name) {
      params.name = queryForm.name;
    }
    const [tree, list] = await Promise.all([
      getOrgTreeApi(params),
      // /org/tree 节点不带 code/status（精简 VO），需从 /org/list 按 id 补齐
      getOrgListApi(queryForm.name ? { nameLike: queryForm.name } : undefined),
    ]);
    // 树节点补齐 code 与 status（列表展示需要）
    const metaById = new Map(list.map((item) => [item.id, item]));
    const fillMeta = (nodes: OrgTreeNode[]) => {
      nodes.forEach((node) => {
        const meta = metaById.get(node.id);
        if (meta) {
          node.code = meta.code;
          node.status = meta.status;
        }
        fillMeta(node.children ?? []);
      });
    };
    fillMeta(tree);
    records.value = tree;
    // 每次加载后默认展开全部节点
    expandedRowKeys.value = collectIds(tree);
  } finally {
    loading.value = false;
  }
}

/** 查询 */
function handleSearch() {
  loadData();
}

/** 重置 */
function handleReset() {
  queryForm.name = undefined;
  loadData();
}

/** 展开/收起变化 */
function handleExpandedRowsChange(keys: readonly (number | string)[]) {
  expandedRowKeys.value = keys as number[];
}

/** 打开详情抽屉 */
function openDetail(row: OrgTreeNode) {
  detailId.value = row.id;
  detailOpen.value = true;
}

/** 打开新增抽屉（顶级部门） */
function openCreate() {
  upsertId.value = undefined;
  presetParentId.value = undefined;
  upsertOpen.value = true;
}

/** 打开新增抽屉（新增下级部门） */
function openCreateChild(row: OrgTreeNode) {
  upsertId.value = undefined;
  presetParentId.value = row.id;
  upsertOpen.value = true;
}

/** 打开修改抽屉 */
function openEdit(row: OrgTreeNode) {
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

/** 新增/修改成功：关闭抽屉并刷新树 */
/** 新增/修改表单实例：抽屉底栏按钮通过它提交 */
const upsertRef = ref<InstanceType<typeof OrgUpsert>>();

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
});
</script>

<template>
  <Page>
    <Card>
      <!-- 查询区 -->
      <Form class="mb-4 flex flex-wrap gap-3" layout="inline" :model="queryForm">
        <Form.Item label="部门名称" name="name">
          <Input
            v-model:value="queryForm.name"
            allow-clear
            class="w-56"
            placeholder="请输入部门名称"
            @press-enter="handleSearch"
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
        <Button type="primary" @click="openCreate">新增部门</Button>
      </div>

      <!-- 树形表格（不分页） -->
      <Table
        :columns="columns"
        :data-source="records"
        :expanded-row-keys="expandedRowKeys"
        :loading="loading"
        :pagination="false"
        row-key="id"
        @expanded-rows-change="handleExpandedRowsChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'createTime'">
            {{ formatDateTime(record.createTime) }}
          </template>
          <template v-if="column.key === 'modifyTime'">
            {{ formatDateTime(record.modifyTime) }}
          </template>
          <template v-if="column.key === 'status'">
            <template v-if="record.status">
              <Tag :color="record.status === 'ENABLE' ? 'success' : 'error'">
                {{ statusText(record.status) }}
              </Tag>
            </template>
            <template v-else>-</template>
          </template>
          <template v-if="column.key === 'operation'">
            <Space>
              <Button size="small" type="link" @click="openDetail(record as OrgTreeNode)">详情</Button>
              <Dropdown>
                <Button size="small" type="link">更多</Button>
                <template #overlay>
                  <Menu>
                    <Menu.Item key="addChild" @click="openCreateChild(record as OrgTreeNode)">
                      新增下级
                    </Menu.Item>
                    <Menu.Item key="edit" @click="openEdit(record as OrgTreeNode)">修改</Menu.Item>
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
      title="部门详情"
      width="560px"
    >
      <OrgDetail :id="detailId" />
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
      destroy-on-close
      placement="right"
      :title="
        upsertId === undefined
          ? presetParentId === undefined
            ? '新增部门'
            : '新增下级部门'
          : '修改部门'
      "
      width="560px"
    >
      <OrgUpsert
        v-if="upsertOpen"
        ref="upsertRef"
        :id="upsertId"
        :preset-parent-id="presetParentId"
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
