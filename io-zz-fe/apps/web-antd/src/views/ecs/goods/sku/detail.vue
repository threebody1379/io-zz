<script setup lang="ts">
import type {
  GoodsAttrDTO,
  GoodsSkuDTO,
  OrderDeliveryType,
  OrderItemType,
  WebOption,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { Spin, Tag } from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import {
  getAvailableDeliveryTypesByType,
  getGoodsAttrListApi,
  getGoodsSkuDeliveryTypeOptions,
  getGoodsSkuDetailApi,
  getGoodsSkuTypeOptions,
  GOODS_SKU_DELIVERY_TYPE_OPTIONS,
  GOODS_SKU_TYPE_OPTIONS,
} from '#/api';
import AttachmentGallery from '#/components/attachment/AttachmentGallery.vue';

const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | GoodsSkuDTO>(null);

/** 商品类型 / 履约方式字典（内置兜底作为初值，不阻塞详情加载） */
const typeOptions = ref<WebOption[]>(GOODS_SKU_TYPE_OPTIONS);
const deliveryTypeOptions = ref<WebOption[]>(GOODS_SKU_DELIVERY_TYPE_OPTIONS);

getGoodsSkuTypeOptions().then((options) => {
  typeOptions.value = options;
});
getGoodsSkuDeliveryTypeOptions().then((options) => {
  deliveryTypeOptions.value = options;
});

function typeText(type?: OrderItemType) {
  return (
    typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}

/** 履约方式展示：显式声明优先，未声明按商品类型的可用集合（后端 Sku.ProductType 口径） */
const deliveryMethodTexts = computed(() => {
  const detail = detailData.value;
  if (!detail) return [];
  const declared = detail.deliveryMethods ?? [];
  const codes =
    declared.length > 0
      ? declared
      : getAvailableDeliveryTypesByType(detail.type, typeOptions.value);
  const labels = codes.map(
    (code: OrderDeliveryType) =>
      deliveryTypeOptions.value.find((item) => item.code === code)?.name ??
      code,
  );
  return declared.length > 0 || codes.length === 1
    ? labels
    : [`按缺省（${labels.join(' / ')}）`];
});

/**
 * 销售属性选项映射：attrId → (optionCode → optionName)，用于将存储的 code 翻译为展示名
 */
const attrOptionMap = ref<Record<number, Record<string, string>>>({});

/** 按属性分组后的销售属性（同一 attrId 可能多行：MULTI_SELECT） */
const groupedAttrs = computed(() => {
  const map = new Map<number, { attrName?: string; values: string[] }>();
  (detailData.value?.attrs ?? []).forEach((a) => {
    const entry = map.get(a.attrId!) ?? { attrName: a.attrName, values: [] };
    entry.attrName = entry.attrName || a.attrName;
    const display =
      attrOptionMap.value[a.attrId!]?.[a.attrValue ?? ''] ?? a.attrValue ?? '';
    entry.values.push(display || '-');
    map.set(a.attrId!, entry);
  });
  return [...map.entries()].map(([attrId, v]) => ({ attrId, ...v }));
});

function statusColor(status?: GoodsSkuDTO['status']) {
  if (status === 'ENABLE') return 'success';
  if (status === 'DISABLE') return 'error';
  return 'default';
}

function statusText(status?: GoodsSkuDTO['status']) {
  if (status === 'ENABLE') return '启用';
  if (status === 'DISABLE') return '禁用';
  return '-';
}

/** 加载 SKU 可挂的销售属性定义，构建选项翻译表 */
async function loadAttrOptions() {
  const attrs = await getGoodsAttrListApi({ limitSize: 1000 }).catch(() => []);
  const map: Record<number, Record<string, string>> = {};
  (attrs as GoodsAttrDTO[])
    .filter((a) => (a.scopes ?? []).includes('SKU') && a.status === 'ENABLE')
    .forEach((a) => {
      const inner: Record<string, string> = {};
      (a.options ?? []).forEach((o) => {
        inner[o.code] = o.name;
      });
      map[a.id!] = inner;
    });
  attrOptionMap.value = map;
}

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    try {
      if (id === undefined || !Number.isInteger(id) || id <= 0) {
        return;
      }
      await loadAttrOptions();
      detailData.value = await getGoodsSkuDetailApi(id as number);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);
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
            <div class="text-xs text-muted-foreground">SKU名称</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.name || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">SKU编码</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.code || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属SPU</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.spuName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">分类</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.categoryName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">品牌</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.brandName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">销售价</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.price != null ? `¥${detailData.price}` : '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">市场价</div>
            <div class="mt-1 break-all text-sm">
              {{
                detailData.marketPrice != null
                  ? `¥${detailData.marketPrice}`
                  : '-'
              }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">排序</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.priority ?? 0 }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">商品类型</div>
            <div class="mt-1 text-sm">{{ typeText(detailData.type) }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">支持履约方式</div>
            <div class="mt-1 flex flex-wrap items-center gap-1">
              <Tag
                v-for="(text, i) in deliveryMethodTexts"
                :key="i"
                class="m-0"
              >
                {{ text }}
              </Tag>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">图片</div>
            <div class="mt-1">
              <img
                v-if="detailData.image"
                :src="detailData.image"
                alt="图片"
                class="h-16 w-16 rounded border border-border object-contain"
              />
              <span v-else>-</span>
            </div>
          </div>
        </div>
      </section>

      <template v-if="groupedAttrs.length">
        <div class="my-5 border-t border-dashed border-border"></div>
        <section>
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">销售属性</span>
          </div>
          <div class="grid grid-cols-2 gap-x-6 gap-y-4">
            <div v-for="g in groupedAttrs" :key="g.attrId" class="col-span-2">
              <div class="text-xs text-muted-foreground">
                {{ g.attrName || '属性' }}
              </div>
              <div class="mt-1 flex flex-wrap items-center gap-1">
                <Tag v-for="(v, i) in g.values" :key="i" class="m-0">{{
                  v
                }}</Tag>
              </div>
            </div>
          </div>
        </section>
      </template>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">附件</span>
        </div>
        <AttachmentGallery :items="detailData.attachments" />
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
            <div class="mt-1 break-all text-sm">
              {{ detailData.creator || '-' }}
            </div>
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
    </template>
  </Spin>
</template>
