<script setup lang="ts">
import type { MerchantDTO, WebOption } from '#/api';

import { computed, ref, watch } from 'vue';

import { Image, Spin, Tag } from 'ant-design-vue';

import { getMerchantDetailApi, getMerchantWebOptionsApi } from '#/api';
import { formatDateTime } from '#/utils/time';

/** 详情 ID，undefined 时清空 */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<MerchantDTO | null>(null);

const typeOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);
const usageOptions = ref<WebOption[]>([]);
const fileTypeOptions = ref<WebOption[]>([]);

getMerchantWebOptionsApi()
  .then((groups) => {
    typeOptions.value = groups.types ?? [];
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

/** 使用场景编码 → 名称（模板内保持单行，避免标签换行与格式化冲突） */
const usageText = (code?: string) => optionText(usageOptions.value, code);
/** 附件类型编码 → 名称 */
const fileTypeText = (code?: string) => optionText(fileTypeOptions.value, code);

/** 状态 → 标签色 */
function statusColor(status?: MerchantDTO['status']) {
  if (status === 'ENABLE') return 'success';
  if (status === 'DISABLE') return 'error';
  return 'default';
}

/** 地址拼装：省市区镇 + 详细地址 */
const addressText = computed(() => {
  const data = detailData.value;
  if (!data) return '-';
  const text = [data.province, data.city, data.district, data.town, data.detail]
    .filter((item) => !!item)
    .join(' ');
  return text || '-';
});

/** 经纬度展示 */
const coordinateText = computed(() => {
  const data = detailData.value;
  if (!data || data.longitude == null || data.latitude == null) return '-';
  return `${data.longitude}, ${data.latitude}`;
});

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    try {
      if (id === undefined || !Number.isInteger(id) || id <= 0) {
        return;
      }
      detailData.value = await getMerchantDetailApi(id as number);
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
      <!-- 基本信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基本信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">商户名称</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.name || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">商户编码</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.code || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">商户类型</div>
            <div class="mt-1 text-sm">
              {{ optionText(typeOptions, detailData.type) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">
                {{ detailData.status === 'ENABLE' ? '启用' : '禁用' }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">联系人</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.contactName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">联系电话</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.phone || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">营业时间</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.businessHours || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">排序</div>
            <div class="mt-1 text-sm">{{ detailData.priority ?? 0 }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">门店能力</div>
            <div class="mt-1 flex flex-wrap gap-2">
              <template v-if="detailData.features?.length">
                <Tag
                  v-for="feature in detailData.features"
                  :key="feature"
                  color="blue"
                >
                  {{ optionText(featureOptions, feature) }}
                </Tag>
              </template>
              <span v-else>-</span>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">门头图</div>
            <div class="mt-1">
              <Image
                v-if="detailData.logo"
                :src="detailData.logo"
                class="h-16 w-16 rounded border border-border object-contain"
              />
              <span v-else>-</span>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">商户说明</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.description || '-' }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 门店地址 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">门店地址</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">地址</div>
            <div class="mt-1 break-all text-sm">{{ addressText }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">省编码</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.provinceCode || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">市编码</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.cityCode || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">区县编码</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.districtCode || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">镇编码</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.townCode || '-' }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">经纬度</div>
            <div class="mt-1 break-all text-sm">{{ coordinateText }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">位置名称</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.poiName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">POI ID</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.poiId || '-' }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 附件 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">附件</span>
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
