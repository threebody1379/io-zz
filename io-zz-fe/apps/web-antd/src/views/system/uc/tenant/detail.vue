<script setup lang="ts">
import type { TenantDTO, TenantType, WebOption } from '#/api';

import { ref, watch } from 'vue';

import { message, Space, Spin, Tag } from 'ant-design-vue';

import { getTenantDetailApi, getTenantTypeOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

/** 需要展示详情的租户 ID，undefined 时抽屉内容为空 */
const props = defineProps<{
  id?: number;
}>();

/** 租户类型下拉选项（web-options 缓存，含内置兜底） */
const typeOptions = ref<WebOption[]>([]);
const detailData = ref<TenantDTO | null>(null);
const loading = ref(false);

/** 租户类型 → 文本 */
function typeText(type?: TenantType) {
  return (
    typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}

/** 是否为完整 URL（可点击跳转） */
function isExternalUrl(value: string) {
  return /^https?:\/\//i.test(value);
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
      detailData.value = await getTenantDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('租户详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getTenantTypeOptions().then((options) => {
  typeOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 租户信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">租户信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">租户编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">租户名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">租户类型</div>
            <div class="mt-1">
              <Tag color="processing">{{ typeText(detailData.type) }}</Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">过期时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.expireTime, '长期有效') }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">联系人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.contact || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">邮箱</div>
            <div class="mt-1 break-all text-sm">{{ detailData.email || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">地址</div>
            <div class="mt-1 break-all text-sm">{{ detailData.address || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">网站</div>
            <div class="mt-1">
              <template v-if="detailData.websites?.length">
                <Space :size="4" wrap>
                  <a
                    v-for="website in detailData.websites"
                    :key="website"
                    :href="isExternalUrl(website) ? website : undefined"
                    :target="isExternalUrl(website) ? '_blank' : undefined"
                    class="text-primary hover:underline"
                    rel="noopener noreferrer"
                  >
                    {{ website }}
                  </a>
                </Space>
              </template>
              <span v-else>-</span>
            </div>
          </div>
        </div>
      </section>

      <!-- 系统信息 -->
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
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.createTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.modifier || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.modifyTime) }}</div>
          </div>
        </div>
      </section>
    </div>
  </Spin>
</template>
