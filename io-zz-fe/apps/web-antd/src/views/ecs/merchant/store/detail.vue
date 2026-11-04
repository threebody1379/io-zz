<script setup lang="ts">
import type { MerchantStoreDTO, WebOption } from '#/api';

import { ref, watch } from 'vue';

import { Image, Spin, Tag } from 'ant-design-vue';

import {
  getMerchantStoreDetailApi,
  getMerchantStoreWebOptionsApi,
  getMerchantStoreStatusOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<MerchantStoreDTO | null>(null);

const statusOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);
const usageOptions = ref<WebOption[]>([]);
const fileTypeOptions = ref<WebOption[]>([]);

getMerchantStoreStatusOptions().then((options) => {
  statusOptions.value = options;
});
getMerchantStoreWebOptionsApi()
  .then((groups) => {
    featureOptions.value = groups.features ?? [];
    usageOptions.value = groups.usageTypes ?? [];
    fileTypeOptions.value = groups.fileTypes ?? [];
  })
  .catch(() => {
    // 字典失败时回退原始编码展示
  });

function optionText(options: WebOption[], code?: string) {
  if (!code) return '-';
  return options.find((item) => item.code === code)?.name ?? code;
}

const usageText = (code?: string) => optionText(usageOptions.value, code);
const fileTypeText = (code?: string) => optionText(fileTypeOptions.value, code);

function addressText(row: MerchantStoreDTO) {
  return [row.province, row.city, row.district, row.town, row.detail]
    .filter(Boolean)
    .join(' ');
}

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    try {
      if (id === undefined || !Number.isInteger(id) || id <= 0) return;
      detailData.value = await getMerchantStoreDetailApi(id as number);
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
            <div class="text-xs text-muted-foreground">门店名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">门店编码（支付门店号）</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">归属商户</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.merchantName || `#${detailData.merchantId}` }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag
                :color="detailData.status === 'ENABLE' ? 'success' : 'error'"
              >
                {{ optionText(statusOptions, detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">门店联系人</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.contactName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">门店电话</div>
            <div class="mt-1 break-all text-sm">{{ detailData.phone || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">营业时间</div>
            <div class="mt-1 text-sm">
              {{ detailData.businessHours || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">门店能力</div>
            <div class="mt-1 flex flex-wrap gap-1">
              <Tag
                v-for="code in detailData.features"
                :key="code"
                color="blue"
              >
                {{ optionText(featureOptions, code) }}
              </Tag>
              <span v-if="!detailData.features?.length" class="text-sm">-</span>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">排序</div>
            <div class="mt-1 text-sm">{{ detailData.priority ?? 0 }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">门店说明</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.description || '-' }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">经营地址</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">省 / 市 / 区(县) / 镇</div>
            <div class="mt-1 text-sm">
              {{
                [
                  detailData.province,
                  detailData.city,
                  detailData.district,
                  detailData.town,
                ]
                  .filter(Boolean)
                  .join(' ') || '-'
              }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">完整地址</div>
            <div class="mt-1 break-all text-sm">
              {{ addressText(detailData) || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">经度 / 纬度</div>
            <div class="mt-1 text-sm">
              {{ detailData.longitude ?? '-' }} / {{ detailData.latitude ?? '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">POI</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.poiName || '-' }} {{ detailData.poiId || '' }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">门店附件</span>
        </div>
        <div
          v-if="detailData.attachments?.length"
          class="grid grid-cols-2 gap-3"
        >
          <div
            v-for="item in detailData.attachments"
            :key="item.url"
            class="flex items-center gap-3 rounded border border-border p-2"
          >
            <Image
              v-if="item.fileType === 'IMAGE'"
              :src="item.url"
              class="h-14 w-14 rounded object-cover"
            />
            <div
              v-else
              class="flex h-14 w-14 items-center justify-center rounded bg-muted/30 text-muted-foreground"
            >
              <span class="icon-[lucide--film] text-lg"></span>
            </div>
            <div class="min-w-0">
              <div class="truncate text-sm">{{ item.name || '-' }}</div>
              <div class="mt-1 flex gap-1">
                <Tag>{{ usageText(item.usageType) }}</Tag>
                <Tag color="blue">{{ fileTypeText(item.fileType) }}</Tag>
              </div>
            </div>
          </div>
        </div>
        <div v-else class="text-sm text-muted-foreground">暂无附件</div>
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
