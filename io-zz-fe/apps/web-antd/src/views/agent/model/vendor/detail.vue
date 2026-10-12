<script setup lang="ts">
import type { EnableStatus, VendorDTO, WebOption } from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import { getVendorDetailApi, getVendorProtocolTypeOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const protocolTypeOptions = ref<WebOption[]>([]);
const detailData = ref<null | VendorDTO>(null);
const loading = ref(false);

const protocolTypeText = computed(() => {
  const type = detailData.value?.protocolType;
  return protocolTypeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
});

const statusText = computed(() => {
  const status = detailData.value?.status;
  return status === 'ENABLE' ? '启用' : status === 'DISABLE' ? '禁用' : '-';
});

function statusColor(status?: EnableStatus) {
  return status === 'ENABLE' ? 'success' : 'default';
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
      detailData.value = await getVendorDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('厂商详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getVendorProtocolTypeOptions().then((options) => {
  protocolTypeOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 基础信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基础信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">厂商名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">厂商编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">协议类型</div>
            <div class="mt-1 break-all text-sm">{{ protocolTypeText }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">{{ statusText }}</Tag>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">基础接口地址</div>
            <div class="mt-1 break-all text-sm">{{ detailData.baseUrl || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">模型列表路径</div>
            <div class="mt-1 break-all text-sm">{{ detailData.modelsPath || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">对话路径</div>
            <div class="mt-1 break-all text-sm">{{ detailData.chatPath || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">Embedding 路径</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.embeddingPath || '-' }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">官网地址</div>
            <div class="mt-1 break-all text-sm">{{ detailData.website || '-' }}</div>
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
    </div>
  </Spin>
</template>
