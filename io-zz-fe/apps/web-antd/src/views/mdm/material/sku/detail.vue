<script setup lang="ts">
import type {
  EnableStatus,
  MaterialType,
  SkuDTO,
  SkuDeliveryMethod,
  SkuFileType,
  WebOption,
} from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  formatSkuAttrValue,
  getSkuDeliveryMethodOptions,
  getSkuDetailApi,
  getSkuMaterialTypeOptions,
  getSkuStatusOptions,
  SKU_FILE_TYPE_OPTIONS,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | SkuDTO>(null);
const loading = ref(false);
const statusOptions = ref<WebOption[]>([]);
const materialTypeOptions = ref<WebOption[]>([]);
const deliveryMethodOptions = ref<WebOption[]>([]);

function statusText(status?: EnableStatus) {
  if (status === 'ENABLE') return '启用';
  if (status === 'DISABLE') return '禁用';
  return status || '-';
}

function materialText(data: SkuDTO) {
  if (data.materialName) {
    return data.materialCode ? `${data.materialCode} ${data.materialName}` : data.materialName;
  }
  return '-';
}

function fileTypeText(fileType?: SkuFileType) {
  return (
    SKU_FILE_TYPE_OPTIONS.find((item) => item.code === fileType)?.name ??
    fileType ??
    '-'
  );
}

function materialTypeText(type?: MaterialType) {
  return (
    materialTypeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}

function deliveryMethodsText(methods?: SkuDeliveryMethod[]) {
  if (!methods?.length) return '-';
  return methods
    .map(
      (item) =>
        deliveryMethodOptions.value.find((option) => option.code === item)?.name ?? item,
    )
    .join('、');
}

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      return;
    }
    loading.value = true;
    try {
      detailData.value = await getSkuDetailApi(id, {
        needAttrValues: true,
        needAttachments: true,
      });
    } catch {
      detailData.value = null;
      message.error('SKU详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getSkuStatusOptions().then((options) => {
  statusOptions.value = options;
});
getSkuMaterialTypeOptions().then((options) => {
  materialTypeOptions.value = options;
});
getSkuDeliveryMethodOptions().then((options) => {
  deliveryMethodOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">SKU信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">SKU编码</div>
          <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">SKU名称</div>
          <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">推荐售价</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.price !== undefined && detailData.price !== null ? `¥${detailData.price}` : '-' }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">主图</div>
          <div class="mt-1 break-all text-sm">
            <a v-if="detailData.image" :href="detailData.image" target="_blank" class="text-primary">
              {{ detailData.image }}
            </a>
            <span v-else>-</span>
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">销售规格</div>
          <div class="mt-1 break-all text-sm">{{ detailData.spec || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">SKU条码</div>
          <div class="mt-1 break-all text-sm">{{ detailData.barcode || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">SKU分类</div>
          <div class="mt-1 break-all text-sm">{{ detailData.categoryName || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">品牌</div>
          <div class="mt-1 break-all text-sm">{{ detailData.brandName || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">物料类型</div>
          <div class="mt-1 break-all text-sm">{{ materialTypeText(detailData.materialType) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">履约方式</div>
          <div class="mt-1 break-all text-sm">
            {{ deliveryMethodsText(detailData.deliveryMethods) }}
          </div>
        </div>
        <div v-if="detailData.deliverCode">
          <div class="text-xs text-muted-foreground">交付物编码</div>
          <div class="mt-1 break-all text-sm">{{ detailData.deliverCode }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">状态</div>
          <div class="mt-1">
            <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(detailData.status) }}
            </Tag>
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">备注</div>
          <div class="mt-1 break-all text-sm">{{ detailData.remark || '-' }}</div>
        </div>
      </div>
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">所属物料</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">物料</div>
          <div class="mt-1 break-all text-sm">{{ materialText(detailData) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">物料规格</div>
          <div class="mt-1 break-all text-sm">{{ detailData.materialSpec || '-' }}</div>
        </div>
      </div>
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">扩展属性</span>
      </div>
      <div v-if="detailData.attrValues?.length" class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div v-for="item in detailData.attrValues" :key="item.attrId">
          <div class="text-xs text-muted-foreground">
            {{ item.attrName || item.attrCode || `属性${item.attrId}` }}
          </div>
          <div class="mt-1 break-all text-sm">
            {{ formatSkuAttrValue(item.attrValue) }}
          </div>
        </div>
      </div>
      <div v-else class="text-sm text-muted-foreground">暂无扩展属性取值</div>
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">附件</span>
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
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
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
    </section>
  </Spin>
</template>
