<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  SupplierAddressInput,
  SupplierCategoryTreeNode,
  SupplierDTO,
  SupplierFileType,
  WebOption,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, TabPane, Table, Tabs, Tag } from 'ant-design-vue';

import {
  getSupplierCategoryTreeApi,
  getSupplierDetailApi,
  getSupplierFileTypeOptions,
  getSupplierTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<SupplierDTO | null>(null);
const loading = ref(false);

/** 子域 Tab：contact / bank / address / attachment / log */
const activeTab = ref('contact');

const typeOptions = ref<WebOption[]>([]);
const fileTypeOptions = ref<WebOption[]>([]);
const categoryTree = ref<SupplierCategoryTreeNode[]>([]);

const categoryNameMap = computed(() => {
  const map = new Map<number, string>();
  const walk = (nodes: SupplierCategoryTreeNode[]) => {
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

function supplierTypeText(type?: string) {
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
function addressRegionText(row: SupplierAddressInput) {
  return [row.province, row.city, row.district, row.town].filter(Boolean).join(' / ') || '-';
}

/** 地址编码拼接（省/市/区/镇） */
function addressRegionCodeText(row: SupplierAddressInput) {
  return [row.provinceCode, row.cityCode, row.districtCode, row.townCode]
    .filter(Boolean)
    .join(' / ') || '-';
}

function fileTypeText(fileType?: SupplierFileType) {
  if (fileType === 'IMAGE') return '图片';
  if (fileType === 'VIDEO') return '视频';
  if (fileType === 'DOC') return '文档';
  if (fileType === 'OTHER') return '其它';
  return '-';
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

const bankColumns: TableColumnsType = [
  { dataIndex: 'bankName', key: 'bankName', title: '开户银行', width: 130 },
  { dataIndex: 'bankBranch', key: 'bankBranch', title: '开户支行', width: 140 },
  { dataIndex: 'accountName', key: 'accountName', title: '账户名称', minWidth: 150 },
  { dataIndex: 'accountNo', key: 'accountNo', title: '银行账号', minWidth: 170 },
  { dataIndex: 'accountType', key: 'accountType', title: '账户类型', width: 100 },
  { dataIndex: 'isDefault', key: 'isDefault', title: '默认', width: 70 },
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
        getSupplierDetailApi(id, {
          needContacts: true,
          needBanks: true,
          needAddresses: true,
          needAttachments: true,
          needLogs: true,
        }),
        getSupplierCategoryTreeApi({ limitSize: 2000 })
          .then((tree) => { categoryTree.value = tree; })
          .catch(() => { categoryTree.value = []; }),
      ]);
      detailData.value = detail;
    } catch {
      detailData.value = null;
      message.error('供应商详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getSupplierTypeOptions().then((options) => { typeOptions.value = options; });
getSupplierFileTypeOptions().then((options) => { fileTypeOptions.value = options; });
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
            <div class="text-xs text-muted-foreground">供应商编码</div>
            <div class="text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">供应商名称</div>
            <div class="text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">简称</div>
            <div class="text-sm">{{ detailData.shortName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">供应商类型</div>
            <div class="text-sm">{{ supplierTypeText(detailData.supplierType) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属分类</div>
            <div class="text-sm">{{ categoryName(detailData.categoryId) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">统一社会信用代码/税号</div>
            <div class="text-sm">{{ detailData.taxNo || '-' }}</div>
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
            <div class="text-xs text-muted-foreground">经营/联系地址</div>
            <div class="text-sm">{{ detailData.address || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">备注</div>
            <div class="text-sm">{{ detailData.remark || '-' }}</div>
          </div>
        </div>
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
        <TabPane key="bank" tab="银行账户">
          <Table :columns="bankColumns" :data-source="detailData.banks ?? []" :pagination="false" row-key="id" size="small">
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'accountType'">
                {{ optionText([{ code: 'PUBLIC', name: '对公账户' }, { code: 'PRIVATE', name: '私人账户' }], record.accountType) }}
              </template>
              <template v-if="column.key === 'isDefault'">
                {{ yesNoText(Boolean(record.isDefault)) }}
              </template>
            </template>
            <template #emptyText><span class="text-xs text-muted-foreground">暂未维护银行账户</span></template>
          </Table>
        </TabPane>
        <TabPane key="address" tab="地址">
          <Table :columns="addressColumns" :data-source="detailData.addresses ?? []" :pagination="false" row-key="id" size="small">
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'region'">
                {{ addressRegionText(record as SupplierAddressInput) }}
              </template>
              <template v-if="column.key === 'regionCode'">
                <span class="text-xs text-muted-foreground">{{ addressRegionCodeText(record as SupplierAddressInput) }}</span>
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
                {{ fileTypeText(record.fileType as SupplierFileType) }}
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
    <div v-else class="py-10 text-center text-sm text-muted-foreground">暂无供应商详情</div>
  </Spin>
</template>
