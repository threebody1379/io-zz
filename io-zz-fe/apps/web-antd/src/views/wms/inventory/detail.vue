<script setup lang="ts">
import type { WmsCoreLpnDTO, WmsCoreLpnType } from '#/api';

import { ref, watch } from 'vue';

import { Spin } from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import { getWmsCoreLpnDetailApi, getWmsCoreLpnTypeOptions } from '#/api';

/** 详情 ID，undefined 时不加载 */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | WmsCoreLpnDTO>(null);
const typeOptions = ref<{ code: string; name: string }[]>([]);

/** 数量格式化（3 位小数） */
function fmt(value?: number | null) {
  return value === undefined || value === null ? '-' : Number(value).toFixed(3);
}

/** 容器类型 → 文本 */
function typeText(type?: WmsCoreLpnType) {
  return (
    typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}

watch(
  () => props.id,
  async (id) => {
    detailData.value = null;
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      return;
    }
    loading.value = true;
    try {
      detailData.value = await getWmsCoreLpnDetailApi(id);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getWmsCoreLpnTypeOptions()
  .then((list) => {
    typeOptions.value = list;
  })
  .catch(() => {
    typeOptions.value = [];
  });
</script>

<template>
  <Spin :spinning="loading">
    <template v-if="detailData">
      <!-- LPN 信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">LPN 信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">LPN 编码</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.code || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">容器类型</div>
            <div class="mt-1 text-sm">{{ typeText(detailData.lpnType) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属仓库</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.warehouseName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">当前库位</div>
            <div class="mt-1 break-all text-sm">
              {{
                detailData.locationCode ||
                (detailData.locationId
                  ? String(detailData.locationId)
                  : '在途/未上架')
              }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">商品SKU</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.skuName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">SKU编码</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.skuCode || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">批次号</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.batchNo || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">生产日期 / 有效期至</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.productionDate || '-' }} /
              {{ detailData.expiryDate || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">单件重量（kg）</div>
            <div class="mt-1 text-sm">{{ fmt(detailData.unitWeight) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">单件体积（cm³）</div>
            <div class="mt-1 text-sm">{{ fmt(detailData.unitVolume) }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">备注</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.remark || '-' }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 库存数量 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">库存数量</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">可用数量</div>
            <div class="mt-1 text-sm font-semibold text-success">
              {{ fmt(detailData.availableQty) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">锁定数量</div>
            <div class="mt-1 text-sm">{{ fmt(detailData.lockedQty) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">冻结数量</div>
            <div class="mt-1 text-sm">{{ fmt(detailData.frozenQty) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">总数量</div>
            <div class="mt-1 text-sm font-semibold">
              {{ fmt(detailData.totalQty) }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">说明</div>
            <div class="mt-1 text-xs text-text-tertiary">
              可用 + 锁定 + 冻结 = 总量；数量只能通过库存作业变更，LPN
              不提供直接编辑。
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 系统信息 -->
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
            <div class="mt-1 text-sm">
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
            <div class="mt-1 text-sm">
              {{ formatDateTime(detailData.modifyTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">数据版本</div>
            <div class="mt-1 text-sm">{{ detailData.version ?? '-' }}</div>
          </div>
        </div>
      </section>
    </template>
  </Spin>
</template>
