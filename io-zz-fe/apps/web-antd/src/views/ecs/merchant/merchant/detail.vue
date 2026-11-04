<script setup lang="ts">
import type { MerchantDTO, MerchantStoreDTO, WebOption } from '#/api';

import { ref, watch } from 'vue';

import { Image, Spin, Tag } from 'ant-design-vue';

import {
  getMerchantDetailApi,
  getMerchantWebOptionsApi,
  getMerchantStoreListApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

/** 详情 ID，undefined 时清空 */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<MerchantDTO | null>(null);
const stores = ref<MerchantStoreDTO[]>([]);

const typeOptions = ref<WebOption[]>([]);
const usageOptions = ref<WebOption[]>([]);
const fileTypeOptions = ref<WebOption[]>([]);

getMerchantWebOptionsApi()
  .then((groups) => {
    typeOptions.value = groups.types ?? [];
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

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    stores.value = [];
    try {
      if (id === undefined || !Number.isInteger(id) || id <= 0) {
        return;
      }
      detailData.value = await getMerchantDetailApi(id as number);
      stores.value = await getMerchantStoreListApi({ merchantId: id, limitSize: 200 });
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
            <div class="text-xs text-muted-foreground">排序</div>
            <div class="mt-1 text-sm">{{ detailData.priority ?? 0 }}</div>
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

      <!-- 旗下门店 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">旗下门店（{{ stores.length }}）</span>
        </div>
        <div v-if="stores.length === 0" class="text-sm text-muted-foreground">
          该商户暂无门店
        </div>
        <ul v-else class="mt-2 space-y-2">
          <li
            v-for="store in stores"
            :key="store.id"
            class="rounded border border-border p-2 text-sm"
          >
            <div class="flex items-center justify-between">
              <span class="font-medium">{{ store.name }}</span>
              <Tag :color="store.status === 'ENABLE' ? 'success' : 'error'">
                {{ store.status === 'ENABLE' ? '启用' : '禁用' }}
              </Tag>
            </div>
            <div class="mt-1 text-xs text-muted-foreground">
              门店编码：{{ store.code || '-' }} · 营业时间：{{
                store.businessHours || '-'
              }}
            </div>
            <div class="mt-1 text-xs text-muted-foreground">
              {{ [store.province, store.city, store.district, store.detail].filter(Boolean).join(' ') || '地址未填写' }}
            </div>
          </li>
        </ul>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 商户级证照附件 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">证照附件</span>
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
