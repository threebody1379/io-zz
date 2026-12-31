<script setup lang="ts">
import type {
  MaterialBarcodeType,
  MaterialCategoryTreeNode,
  MaterialDTO,
  MaterialFileType,
  MaterialHazardLevel,
  MaterialType,
  SkuDTO,
  UnitDTO,
  WebOption,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, TabPane, Table, Tabs, Tag } from 'ant-design-vue';

import {
  formatMaterialAttrValue,
  getMaterialBarcodeTypeOptions,
  getMaterialCategoryTreeApi,
  getMaterialDetailApi,
  getMaterialHazardLevelOptions,
  getMaterialTypeOptions,
  getSkuListApi,
  getUnitListApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<MaterialDTO | null>(null);
const loading = ref(false);

/** 子域 Tab：barcode / conversion / attr / attachment / log */
const activeTab = ref('barcode');

/** 字典与候选数据 */
const typeOptions = ref<WebOption[]>([]);
const hazardOptions = ref<WebOption[]>([]);
const barcodeTypeOptions = ref<WebOption[]>([]);
const categoryTree = ref<MaterialCategoryTreeNode[]>([]);
const unitList = ref<UnitDTO[]>([]);
/** 当前物料关联的 SKU（按 materialId 反查） */
const relatedSkus = ref<SkuDTO[]>([]);

/** 分类 ID → 名称 */
const categoryNameMap = computed(() => {
  const map = new Map<number, string>();
  const walk = (nodes: MaterialCategoryTreeNode[]) => {
    nodes.forEach((node) => {
      map.set(node.id, node.name);
      walk(node.children ?? []);
    });
  };
  walk(categoryTree.value);
  return map;
});

/** 单位编码 → 名称 */
const unitNameMap = computed(() => {
  const map = new Map<string, string>();
  unitList.value.forEach((item) => {
    if (item.code) {
      map.set(item.code, item.name);
    }
  });
  return map;
});

/** 字典 code → 中文 */
function optionText(options: WebOption[], code?: string) {
  if (!code) return '-';
  return options.find((item) => item.code === code)?.name ?? code;
}

/** 物料类型文本 */
function materialTypeText(type?: MaterialType) {
  return optionText(typeOptions.value, type);
}

/** 危化等级文本 */
function hazardLevelText(level?: MaterialHazardLevel) {
  return optionText(hazardOptions.value, level);
}

/** 条码类型文本 */
function barcodeTypeText(type?: MaterialBarcodeType) {
  return optionText(barcodeTypeOptions.value, type);
}

/** 分类名称 */
function categoryName(categoryId?: number) {
  return categoryId === undefined || categoryId === null
    ? '-'
    : (categoryNameMap.value.get(categoryId) ?? '-');
}

/** 单位展示（编码 + 名称） */
function unitText(code?: string) {
  if (!code) return '-';
  const name = unitNameMap.value.get(code);
  return name ? `${name}（${code}）` : code;
}

/** 布尔 → 文本 */
function yesNoText(value?: boolean) {
  return value ? '是' : '否';
}

/** 状态 → 文本 */
function statusText(status?: string) {
  if (status === 'ENABLE') return '启用';
  if (status === 'DISABLE') return '禁用';
  return status || '-';
}

/** 附件文件类型 → 文本 */
function fileTypeText(fileType?: MaterialFileType) {
  if (fileType === 'IMAGE') return '图片';
  if (fileType === 'VIDEO') return '视频';
  if (fileType === 'DOC') return '文档';
  if (fileType === 'OTHER') return '其它';
  return '-';
}

/** 变更类型 → 文本 */
function logActionText(action?: string) {
  if (action === 'CREATE') return '创建';
  if (action === 'UPDATE') return '修改';
  return action || '-';
}

/** 条码列 */
const barcodeColumns = [
  { dataIndex: 'code', key: 'code', title: '条码值', minWidth: 180 },
  { dataIndex: 'type', key: 'type', title: '编码体系', width: 110 },
  { dataIndex: 'unitCode', key: 'unitCode', title: '计量单位', width: 140 },
  { dataIndex: 'isPrimary', key: 'isPrimary', title: '主条码', width: 90 },
];

/** 关联 SKU 列 */
const skuColumns = [
  { dataIndex: 'code', key: 'code', title: 'SKU编码', width: 150 },
  { dataIndex: 'name', key: 'name', title: 'SKU名称', minWidth: 160 },
  { dataIndex: 'spec', key: 'spec', title: '销售规格', width: 140 },
  { dataIndex: 'barcode', key: 'barcode', title: 'SKU条码', width: 150 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
];

/** 换算列 */
const conversionColumns = [
  { dataIndex: 'fromUnitCode', key: 'fromUnitCode', title: '辅助单位', width: 180 },
  { dataIndex: 'factor', key: 'factor', title: '换算系数', minWidth: 140 },
];

/** 日志列 */
const logColumns = [
  { dataIndex: 'action', key: 'action', title: '类型', width: 90 },
  { dataIndex: 'summary', key: 'summary', title: '变更摘要', minWidth: 220 },
  { dataIndex: 'creator', key: 'creator', title: '操作人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '操作时间', width: 170 },
];

watch(
  () => props.id,
  async (id) => {
    activeTab.value = 'barcode';
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      relatedSkus.value = [];
      return;
    }
    loading.value = true;
    try {
      const [detail] = await Promise.all([
        getMaterialDetailApi(id, {
          needLogs: true,
          needPrimaryBarcode: true,
          needBarcodes: true,
          needAttrValues: true,
          needUnitConversions: true,
          needAttachments: true,
        }),
        getMaterialCategoryTreeApi({ limitSize: 2000 })
          .then((tree) => {
            categoryTree.value = tree;
          })
          .catch(() => {
            categoryTree.value = [];
          }),
        getUnitListApi({ limitSize: 1000 })
          .then((list) => {
            unitList.value = list;
          })
          .catch(() => {
            unitList.value = [];
          }),
        getSkuListApi({ materialId: id, limitSize: 1000 })
          .then((list) => {
            relatedSkus.value = list ?? [];
          })
          .catch(() => {
            relatedSkus.value = [];
          }),
      ]);
      detailData.value = detail;
    } catch {
      detailData.value = null;
      message.error('物料详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMaterialTypeOptions().then((options) => {
  typeOptions.value = options;
});
getMaterialHazardLevelOptions().then((options) => {
  hazardOptions.value = options;
});
getMaterialBarcodeTypeOptions().then((options) => {
  barcodeTypeOptions.value = options;
});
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
            <div class="text-xs text-muted-foreground">物料编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">物料名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">规格型号</div>
            <div class="mt-1 break-all text-sm">{{ detailData.spec || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">来源</div>
            <div class="mt-1 break-all text-sm">{{ detailData.source || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">物料类型</div>
            <div class="mt-1 break-all text-sm">
              {{ materialTypeText(detailData.materialType) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属分类</div>
            <div class="mt-1 break-all text-sm">
              {{ categoryName(detailData.categoryId) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">品牌</div>
            <div class="mt-1 break-all text-sm">{{ detailData.brandName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">基础计量单位</div>
            <div class="mt-1 break-all text-sm">
              {{ unitText(detailData.baseUnitCode) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">规格与管控</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">长（mm）</div>
            <div class="mt-1 break-all text-sm">{{ detailData.length ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">宽（mm）</div>
            <div class="mt-1 break-all text-sm">{{ detailData.width ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">高（mm）</div>
            <div class="mt-1 break-all text-sm">{{ detailData.height ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">体积（cm³）</div>
            <div class="mt-1 break-all text-sm">{{ detailData.volume ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">重量（kg）</div>
            <div class="mt-1 break-all text-sm">{{ detailData.weight ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">危化等级</div>
            <div class="mt-1 break-all text-sm">
              {{ hazardLevelText(detailData.hazardLevel) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">保质期（天）</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.shelfLifeDays ?? '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">批次 / 效期管理</div>
            <div class="mt-1 flex items-center gap-2 text-sm">
              <Tag :color="detailData.batchManaged ? 'blue' : 'default'">
                批次 {{ yesNoText(detailData.batchManaged) }}
              </Tag>
              <Tag :color="detailData.expiryManaged ? 'blue' : 'default'">
                效期 {{ yesNoText(detailData.expiryManaged) }}
              </Tag>
            </div>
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
            <div class="mt-1 break-all text-sm">{{ detailData.creator || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">创建时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.createTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.modifier || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.modifyTime) }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <Tabs v-model:active-key="activeTab" size="small">
        <TabPane key="barcode" tab="条码">
          <div class="mb-3 text-sm font-semibold">
            条码（{{ detailData.barcodes?.length ?? 0 }}）
          </div>
          <Table
            :columns="barcodeColumns"
            :data-source="detailData.barcodes ?? []"
            :pagination="false"
            row-key="id"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'type'">
                {{ barcodeTypeText(record.type) }}
              </template>
              <template v-if="column.key === 'unitCode'">
                {{ unitText(record.unitCode) }}
              </template>
              <template v-if="column.key === 'isPrimary'">
                <Tag :color="record.isPrimary ? 'green' : 'default'">
                  {{ record.isPrimary ? '是' : '否' }}
                </Tag>
              </template>
            </template>
            <template #emptyText>
              <span class="text-muted-foreground">暂无条码</span>
            </template>
          </Table>
        </TabPane>

        <TabPane key="sku" tab="关联SKU">
          <div class="mb-3 text-sm font-semibold">
            SKU（{{ relatedSkus.length }}）
          </div>
          <Table
            :columns="skuColumns"
            :data-source="relatedSkus"
            :pagination="false"
            row-key="id"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'status'">
                {{ record.status === 'ENABLE' ? '启用' : '禁用' }}
              </template>
            </template>
            <template #emptyText>
              <span class="text-muted-foreground">暂无关联 SKU</span>
            </template>
          </Table>
        </TabPane>

        <TabPane key="conversion" tab="单位换算">
          <div class="mb-3 text-sm font-semibold">
            单位换算（{{ detailData.unitConversions?.length ?? 0 }}）
          </div>
          <Table
            :columns="conversionColumns"
            :data-source="detailData.unitConversions ?? []"
            :pagination="false"
            row-key="id"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'fromUnitCode'">
                {{ unitText(record.fromUnitCode) }}
              </template>
              <template v-if="column.key === 'factor'">
                1 {{ record.fromUnitCode }} =
                {{ record.factor }} {{ detailData.baseUnitCode || '-' }}
              </template>
            </template>
            <template #emptyText>
              <span class="text-muted-foreground">暂无换算行</span>
            </template>
          </Table>
        </TabPane>

        <TabPane key="attr" tab="扩展属性">
          <div class="mb-3 text-sm font-semibold">
            扩展属性（{{ detailData.attrValues?.length ?? 0 }}）
          </div>
          <div v-if="detailData.attrValues?.length" class="grid grid-cols-2 gap-x-6 gap-y-4">
            <div v-for="item in detailData.attrValues" :key="item.id">
              <div class="text-xs text-muted-foreground">
                {{ item.attrName || item.attrCode || '-' }}
              </div>
              <div class="mt-1 break-all text-sm">
                {{ formatMaterialAttrValue(item.attrValue) }}
              </div>
            </div>
          </div>
          <div v-else class="text-sm text-muted-foreground">暂无扩展属性取值</div>
        </TabPane>

        <TabPane key="attachment" tab="附件">
          <div class="mb-3 text-sm font-semibold">
            附件（{{ detailData.attachments?.length ?? 0 }}）
          </div>
          <div v-if="detailData.attachments?.length" class="space-y-2">
            <div
              v-for="item in detailData.attachments"
              :key="item.id"
              class="flex flex-wrap items-center gap-2 rounded border border-border px-3 py-2"
            >
              <a
                v-if="item.url"
                :href="item.url"
                class="break-all text-sm"
                target="_blank"
              >
                {{ item.name || item.url }}
              </a>
              <span v-else class="text-sm">{{ item.name || '-' }}</span>
              <Tag class="ml-auto" color="blue">{{ fileTypeText(item.fileType) }}</Tag>
            </div>
          </div>
          <div v-else class="text-sm text-muted-foreground">暂无附件</div>
        </TabPane>

        <TabPane key="log" tab="变更日志">
          <div class="mb-3 text-sm font-semibold">
            变更日志（{{ detailData.logs?.length ?? 0 }}）
          </div>
          <Table
            :columns="logColumns"
            :data-source="detailData.logs ?? []"
            :pagination="false"
            :scroll="{ x: 620 }"
            row-key="id"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'action'">
                <Tag :color="record.action === 'CREATE' ? 'green' : 'blue'">
                  {{ logActionText(record.action) }}
                </Tag>
              </template>
              <template v-if="column.key === 'summary'">
                <span class="break-all">{{ record.summary || '-' }}</span>
              </template>
              <template v-if="column.key === 'creator'">
                {{ record.creator || '-' }}
              </template>
              <template v-if="column.key === 'createTime'">
                {{ formatDateTime(record.createTime) }}
              </template>
            </template>
            <template #emptyText>
              <span class="text-muted-foreground">暂无变更记录</span>
            </template>
          </Table>
        </TabPane>
      </Tabs>
    </template>
  </Spin>
</template>
