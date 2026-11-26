<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  StoreAddressInput,
  StoreCategoryTreeNode,
  StoreDTO,
  StoreFileType,
  StoreType,
  StoreTypeOption,
  WebOption,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, TabPane, Table, Tabs, Tag } from 'ant-design-vue';

import {
  getStoreCategoryTreeApi,
  getStoreDetailApi,
  getStoreFileTypeOptions,
  getStoreTypeOptions,
  resolveStoreConfigFields,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<StoreDTO | null>(null);
const loading = ref(false);

/** 子域 Tab：contact / address / attachment / log */
const activeTab = ref('contact');

const typeOptions = ref<StoreTypeOption[]>([]);
const fileTypeOptions = ref<WebOption[]>([]);

/** 按类型解析参数展示项（省市区单独一行展示） */
const configItems = computed(() =>
  resolveStoreConfigFields(detailData.value?.storeType, typeOptions.value)
    .filter((field) => !field.meta.region)
    .map((field) => {
      const raw = detailData.value?.config?.[field.name];
      const value =
        typeof raw === 'string' && field.meta.valueLabels
          ? (field.meta.valueLabels[raw] ?? raw)
          : raw;
      return {
        label: field.meta.label,
        value:
          value === undefined || value === null || value === ''
            ? '-'
            : String(value),
      };
    }),
);

/** 线下门店参数的省市区展示 */
const configRegionText = computed(() => {
  const config = detailData.value?.config ?? {};
  return (
    [config.province, config.city, config.district].filter(Boolean).join(' / ') ||
    '-'
  );
});
const categoryTree = ref<StoreCategoryTreeNode[]>([]);

const categoryNameMap = computed(() => {
  const map = new Map<number, string>();
  const walk = (nodes: StoreCategoryTreeNode[]) => {
    nodes.forEach((node) => {
      map.set(node.id, node.name);
      walk(node.children ?? []);
    });
  };
  walk(categoryTree.value);
  return map;
});

function optionText(options: WebOption[], code?: string) {
  if (!code) return '-';
  return options.find((item) => item.code === code)?.name ?? code;
}

function storeTypeText(type?: StoreType) {
  return optionText(typeOptions.value, type);
}

function categoryName(categoryId?: number) {
  return categoryId === undefined || categoryId === null
    ? '-'
    : (categoryNameMap.value.get(categoryId) ?? '-');
}

function statusText(status?: string) {
  if (status === 'ENABLE') return '启用';
  if (status === 'DISABLE') return '禁用';
  return status || '-';
}

function yesNoText(value?: boolean) {
  return value ? '是' : '否';
}

/** 地址所在地区拼接（省/市/区/镇） */
function addressRegionText(row: StoreAddressInput) {
  return [row.province, row.city, row.district, row.town].filter(Boolean).join(' / ') || '-';
}

/** 地址编码拼接（省/市/区/镇） */
function addressRegionCodeText(row: StoreAddressInput) {
  return [row.provinceCode, row.cityCode, row.districtCode, row.townCode]
    .filter(Boolean)
    .join(' / ') || '-';
}

function fileTypeText(fileType?: StoreFileType) {
  return optionText(fileTypeOptions.value, fileType);
}

function logActionText(action?: string) {
  if (action === 'CREATE') return '创建';
  if (action === 'UPDATE') return '修改';
  return action || '-';
}

const contactColumns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '姓名', width: 120 },
  { dataIndex: 'department', key: 'department', title: '部门', width: 120 },
  { dataIndex: 'phone', key: 'phone', title: '联系电话', width: 150 },
  { dataIndex: 'email', key: 'email', title: '邮箱', minWidth: 180 },
  { dataIndex: 'isPrimary', key: 'isPrimary', title: '主联系人', width: 90 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 70 },
];

const addressColumns: TableColumnsType = [
  { dataIndex: 'contactName', key: 'contactName', title: '联系人', width: 90 },
  { dataIndex: 'contactPhone', key: 'contactPhone', title: '联系电话', width: 120 },
  { key: 'region', title: '所在地区', minWidth: 200 },
  { key: 'regionCode', title: '地区编码', minWidth: 180 },
  { dataIndex: 'detail', key: 'detail', title: '详细地址', minWidth: 160 },
  { dataIndex: 'isDefault', key: 'isDefault', title: '默认', width: 70 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 70 },
];

const attachmentColumns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '附件名称', minWidth: 160 },
  { dataIndex: 'fileType', key: 'fileType', title: '格式', width: 90 },
  { dataIndex: 'url', key: 'url', title: '访问地址', minWidth: 240 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 70 },
];

const logColumns: TableColumnsType = [
  { dataIndex: 'action', key: 'action', title: '类型', width: 90 },
  { dataIndex: 'summary', key: 'summary', title: '变更摘要', minWidth: 220 },
  { dataIndex: 'creator', key: 'creator', title: '操作人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '操作时间', width: 170 },
];

watch(
  () => props.id,
  async (id) => {
    activeTab.value = 'contact';
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      return;
    }
    loading.value = true;
    try {
      const [detail] = await Promise.all([
        getStoreDetailApi(id, {
          needContacts: true,
          needAddresses: true,
          needAttachments: true,
          needLogs: true,
        }),
        getStoreCategoryTreeApi({ limitSize: 2000 })
          .then((tree) => { categoryTree.value = tree; })
          .catch(() => { categoryTree.value = []; }),
      ]);
      detailData.value = detail;
    } catch {
      detailData.value = null;
      message.error('店铺详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getStoreTypeOptions().then((options) => { typeOptions.value = options; });
getStoreFileTypeOptions().then((options) => { fileTypeOptions.value = options; });
</script>

<template>
  <Spin :spinning="loading">
    <template v-if="detailData">
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基本信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">店铺编码</div>
            <div class="text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">店铺名称</div>
            <div class="text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">简称</div>
            <div class="text-sm">{{ detailData.shortName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">店铺类型</div>
            <div class="text-sm">{{ storeTypeText(detailData.storeType) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属分类</div>
            <div class="text-sm">{{ categoryName(detailData.categoryId) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">联系电话</div>
            <div class="text-sm">{{ detailData.phone || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="text-sm">
              <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">版本号</div>
            <div class="text-sm">{{ detailData.version ?? '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">店铺地址</div>
            <div class="text-sm break-all">{{ detailData.address || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">备注</div>
            <div class="text-sm break-all">{{ detailData.remark || '-' }}</div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">店铺参数</span>
        </div>
        <template v-if="configItems.length">
          <div class="grid grid-cols-2 gap-x-6 gap-y-4">
            <div v-for="item in configItems" :key="item.label">
              <div class="text-xs text-muted-foreground">{{ item.label }}</div>
              <div class="text-sm break-all">{{ item.value }}</div>
            </div>
          </div>
          <div v-if="detailData.storeType === 'OFFLINE'" class="mt-4">
            <div class="text-xs text-muted-foreground">所在地区</div>
            <div class="text-sm">{{ configRegionText }}</div>
          </div>
        </template>
        <div v-else class="text-xs text-muted-foreground">当前店铺类型无专属参数</div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">系统信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">创建人</div>
            <div class="text-sm">{{ detailData.creator || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">创建时间</div>
            <div class="text-sm">{{ formatDateTime(detailData.createTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="text-sm">{{ detailData.modifier || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="text-sm">{{ formatDateTime(detailData.modifyTime) }}</div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <Tabs v-model:active-key="activeTab" size="small">
        <TabPane key="contact" tab="联系人">
          <Table :columns="contactColumns" :data-source="detailData.contacts ?? []" :pagination="false" row-key="id" size="small">
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'isPrimary'">
                {{ yesNoText(Boolean(record.isPrimary)) }}
              </template>
            </template>
            <template #emptyText><span class="text-xs text-muted-foreground">暂未维护联系人</span></template>
          </Table>
        </TabPane>
        <TabPane key="address" tab="地址">
          <Table :columns="addressColumns" :data-source="detailData.addresses ?? []" :pagination="false" row-key="id" size="small">
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'region'">
                {{ addressRegionText(record as StoreAddressInput) }}
              </template>
              <template v-if="column.key === 'regionCode'">
                <span class="text-xs text-muted-foreground">{{ addressRegionCodeText(record as StoreAddressInput) }}</span>
              </template>
              <template v-if="column.key === 'isDefault'">
                {{ yesNoText(Boolean(record.isDefault)) }}
              </template>
            </template>
            <template #emptyText><span class="text-xs text-muted-foreground">暂未维护地址</span></template>
          </Table>
        </TabPane>
        <TabPane key="attachment" tab="附件">
          <Table :columns="attachmentColumns" :data-source="detailData.attachments ?? []" :pagination="false" row-key="id" size="small">
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'fileType'">
                {{ fileTypeText(record.fileType as StoreFileType) }}
              </template>
              <template v-if="column.key === 'url'">
                <a :href="record.url" class="break-all text-xs" target="_blank">{{ record.url }}</a>
              </template>
            </template>
            <template #emptyText><span class="text-xs text-muted-foreground">暂未维护附件</span></template>
          </Table>
        </TabPane>
        <TabPane key="log" tab="变更日志">
          <Table :columns="logColumns" :data-source="detailData.logs ?? []" :pagination="false" row-key="id" size="small">
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'action'">
                <Tag :color="record.action === 'CREATE' ? 'success' : 'blue'">
                  {{ logActionText(record.action) }}
                </Tag>
              </template>
              <template v-if="column.key === 'createTime'">
                {{ formatDateTime(record.createTime) }}
              </template>
            </template>
            <template #emptyText><span class="text-xs text-muted-foreground">暂无变更日志</span></template>
          </Table>
        </TabPane>
      </Tabs>
    </template>
    <div v-else class="py-10 text-center text-sm text-muted-foreground">暂无店铺详情</div>
  </Spin>
</template>
