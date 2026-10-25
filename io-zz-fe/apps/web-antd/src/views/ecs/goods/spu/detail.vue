<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  EnableStatus,
  GoodsAttachmentInput,
  GoodsSpuDTO,
  GoodsSpuSkuDTO,
} from '#/api';

import { ref, watch } from 'vue';

import {
  Button,
  Drawer,
  Image,
  message,
  Space,
  Spin,
  TabPane,
  Table,
  Tabs,
  Tag,
} from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import { getGoodsSpuDetailApi, upsertGoodsSpuApi } from '#/api';
import AttachmentManager from '#/components/attachment/AttachmentManager.vue';
import RichTextViewer from '#/components/rich-text/RichTextViewer.vue';

import GoodsSkuDetail from '../sku/detail.vue';
import GoodsSkuUpsert from '../sku/upsert.vue';
import SpuAttrEditor from './attr-editor.vue';

/**
 * SPU 详情（Tab 方式）：基础信息 / 图片 / SKU / 属性
 * @description 图片（SPU 附件）、SKU、属性三个 Tab 均支持查看 + 新增 + 修改：
 * - 图片：AttachmentManager 直接维护附件，保存时按 ref 维度全量覆盖；
 * - SKU：详情接口带 needSku=true，一次返回该 SPU 全部 SKU，新增/修改后刷新详情；
 * - 属性：复用 attr-editor（按 scope=SPU 的属性定义录入取值并保存）。
 */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | GoodsSpuDTO>(null);

/** 当前 Tab（basic / image / sku / attr） */
const activeTab = ref('basic');

/** 图片 Tab：附件编辑态 */
const imageAttachments = ref<GoodsAttachmentInput[]>([]);
const imageSaving = ref(false);

/** ---------- SKU Tab（数据来自 detailData.skus，needSku=true） ---------- */
const skuUpsertOpen = ref(false);
const skuUpsertId = ref<number>();
const skuUpsertRef = ref<InstanceType<typeof GoodsSkuUpsert>>();

const skuDetailOpen = ref(false);
const skuDetailId = ref<number>();
const skuDetailKey = ref(0);

const skuColumns: TableColumnsType = [
  { dataIndex: 'code', key: 'code', title: 'SKU编码', width: 150 },
  { dataIndex: 'name', key: 'name', title: 'SKU名称', minWidth: 140 },
  { dataIndex: 'price', key: 'price', title: '销售价', width: 100 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 80 },
  {
    dataIndex: 'operation',
    key: 'operation',
    title: '操作',
    fixed: 'right',
    width: 120,
  },
];

function openSkuCreate() {
  skuUpsertId.value = undefined;
  skuUpsertOpen.value = true;
}

function openSkuEdit(row: GoodsSpuSkuDTO) {
  skuUpsertId.value = row.id;
  skuUpsertOpen.value = true;
}

function openSkuDetail(row: GoodsSpuSkuDTO) {
  skuDetailId.value = row.id;
  skuDetailKey.value += 1;
  skuDetailOpen.value = true;
}

/** SKU 保存成功后重新拉详情（needSku 会带回最新 SKU 列表） */
async function handleSkuUpsertSuccess() {
  skuUpsertOpen.value = false;
  await loadDetail();
}

function statusColor(status?: EnableStatus) {
  if (status === 'ENABLE') {
    return 'success';
  }
  if (status === 'DISABLE') {
    return 'error';
  }
  return 'default';
}

function statusText(status?: EnableStatus) {
  if (status === 'ENABLE') {
    return '启用';
  }
  if (status === 'DISABLE') {
    return '禁用';
  }
  return '-';
}

/** 详情附件 → 可编辑项 */
function syncImageAttachments() {
  imageAttachments.value = (detailData.value?.attachments ?? []).map((item) => ({
    name: item.name,
    fileType: item.fileType ?? 'IMAGE',
    url: item.url ?? '',
    priority: item.priority ?? 0,
  }));
}

/** 查询详情（切 SPU / 保存后刷新共用） */
async function loadDetail() {
  const id = props.id;
  if (id === undefined || !Number.isInteger(id) || id <= 0) {
    detailData.value = null;
    return;
  }
  loading.value = true;
  try {
    detailData.value = await getGoodsSpuDetailApi(id as number);
    syncImageAttachments();
  } catch {
    // 错误提示由请求层统一处理
  } finally {
    loading.value = false;
  }
}

watch(
  () => props.id,
  async () => {
    detailData.value = null;
    imageAttachments.value = [];
    activeTab.value = 'basic';
    skuUpsertOpen.value = false;
    skuDetailOpen.value = false;
    await loadDetail();
  },
  { immediate: true },
);

/** 保存图片：SPU 附件全量覆盖（空数组即清空） */
async function saveImages() {
  const spu = detailData.value;
  if (!spu?.id) {
    return;
  }
  imageSaving.value = true;
  try {
    await upsertGoodsSpuApi({
      id: spu.id,
      name: spu.name,
      attachments: imageAttachments.value,
    });
    message.success('图片已保存');
    await loadDetail();
  } finally {
    imageSaving.value = false;
  }
}
</script>

<template>
  <Spin :spinning="loading">
    <template v-if="detailData">
      <Tabs v-model:active-key="activeTab" size="small">
        <!-- 基础信息 -->
        <TabPane key="basic" tab="基础信息">
          <div class="grid grid-cols-2 gap-x-6 gap-y-4">
            <div>
              <div class="text-xs text-muted-foreground">SPU名称</div>
              <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">SPU编码</div>
              <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">所属分类</div>
              <div class="mt-1 break-all text-sm">{{ detailData.categoryName || '-' }}</div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">所属品牌</div>
              <div class="mt-1 break-all text-sm">{{ detailData.brandName || '-' }}</div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">排序</div>
              <div class="mt-1 break-all text-sm">{{ detailData.priority ?? 0 }}</div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">状态</div>
              <div class="mt-1">
                <Tag :color="statusColor(detailData.status)">
                  {{ statusText(detailData.status) }}
                </Tag>
              </div>
            </div>
            <div class="col-span-2">
              <div class="text-xs text-muted-foreground">主图</div>
              <div class="mt-1">
                <Image
                  v-if="detailData.image"
                  :src="detailData.image"
                  :width="96"
                  class="rounded border border-border object-contain"
                />
                <span v-else class="text-sm text-muted-foreground">暂无主图</span>
              </div>
            </div>
            <div class="col-span-2">
              <div class="text-xs text-muted-foreground">商品描述</div>
              <div class="mt-1 break-all text-sm">{{ detailData.description || '-' }}</div>
            </div>
          </div>

          <div class="my-5 border-t border-dashed border-border"></div>

          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">图文详情</span>
          </div>
          <RichTextViewer :content="detailData.detail" empty-text="暂无图文详情" />

          <div class="my-5 border-t border-dashed border-border"></div>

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
              <div class="mt-1 break-all text-sm">{{ detailData.modifier || '-' }}</div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">修改时间</div>
              <div class="mt-1 break-all text-sm">
                {{ formatDateTime(detailData.modifyTime) }}
              </div>
            </div>
          </div>
        </TabPane>

        <!-- 图片：SPU 附件（goods_attachment，ref_type=SPU、ref_id=spu_id） -->
        <TabPane key="image" tab="图片">
          <div class="mb-3 flex items-center justify-between gap-3">
            <span class="text-sm font-semibold">SPU 图片（附件）</span>
            <Button type="primary" :loading="imageSaving" @click="saveImages">
              保存图片
            </Button>
          </div>
          <AttachmentManager v-model="imageAttachments" />
          <div class="mt-2 text-xs text-muted-foreground">
            支持上传新图片、编辑名称与顺序、移除，点击「保存图片」后按当前列表全量覆盖。
          </div>
        </TabPane>

        <!-- SKU：查看 + 新增 + 修改 + 详情（数据来自详情接口 needSku） -->
        <TabPane key="sku" tab="SKU">
          <div class="mb-3 flex items-center justify-between gap-3">
            <span class="text-sm font-semibold">
              SKU 列表（{{ detailData.skus?.length ?? 0 }}）
            </span>
            <Button type="primary" @click="openSkuCreate">新增SKU</Button>
          </div>
          <Table
            :columns="skuColumns"
            :data-source="detailData.skus ?? []"
            :pagination="false"
            row-key="id"
            size="small"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'price'">
                {{ (record as GoodsSpuSkuDTO).price != null ? `¥${(record as GoodsSpuSkuDTO).price}` : '-' }}
              </template>
              <template v-if="column.key === 'status'">
                <Tag :color="statusColor((record as GoodsSpuSkuDTO).status)">
                  {{ statusText((record as GoodsSpuSkuDTO).status) }}
                </Tag>
              </template>
              <template v-if="column.key === 'operation'">
                <Space>
                  <Button size="small" type="link" @click="openSkuDetail(record as GoodsSpuSkuDTO)">
                    详情
                  </Button>
                  <Button size="small" type="link" @click="openSkuEdit(record as GoodsSpuSkuDTO)">
                    修改
                  </Button>
                </Space>
              </template>
            </template>
          </Table>
        </TabPane>

        <!-- 属性：查看 + 修改 + 保存 -->
        <TabPane key="attr" tab="属性">
          <SpuAttrEditor :spu="detailData" @saved="loadDetail" />
        </TabPane>
      </Tabs>

      <!-- SKU 详情 -->
      <Drawer
        v-model:open="skuDetailOpen"
        destroy-on-close
        placement="right"
        title="SKU详情"
        width="620px"
      >
        <GoodsSkuDetail :key="skuDetailKey" :id="skuDetailId" />
      </Drawer>

      <!-- SKU 新增 / 修改 -->
      <Drawer
        v-model:open="skuUpsertOpen"
        destroy-on-close
        placement="right"
        :title="skuUpsertId === undefined ? '新增SKU' : '修改SKU'"
        width="560px"
      >
        <GoodsSkuUpsert
          v-if="skuUpsertOpen"
          ref="skuUpsertRef"
          :id="skuUpsertId"
          :spu-id="detailData.id"
          :spu-name="detailData.name"
          @success="handleSkuUpsertSuccess"
        />
        <template #footer>
          <Space class="flex w-full justify-end">
            <Button :disabled="!!skuUpsertRef?.saving" @click="skuUpsertOpen = false">
              取消
            </Button>
            <Button
              :loading="!!skuUpsertRef?.saving"
              type="primary"
              @click="skuUpsertRef?.submit()"
            >
              保存
            </Button>
          </Space>
        </template>
      </Drawer>
    </template>
  </Spin>
</template>
