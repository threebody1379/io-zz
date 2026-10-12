<script setup lang="ts">
import type { EnableStatus, PostDTO, WebOption } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import { getPostDetailApi, getPostStatusOptions } from '#/api';
import { formatDateTime } from '#/utils/time';

/** 需要展示详情的岗位 ID，undefined 时抽屉内容为空 */
const props = defineProps<{
  id?: number;
}>();

/** 岗位状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
const statusOptions = ref<WebOption[]>([]);
const detailData = ref<null | PostDTO>(null);
const loading = ref(false);

/** 岗位状态 → 文本 */
function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-'
  );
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
      detailData.value = await getPostDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('岗位详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getPostStatusOptions().then((options) => {
  statusOptions.value = options;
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
            <div class="text-xs text-muted-foreground">岗位编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">岗位名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">排序优先级</div>
            <div class="mt-1 text-sm">{{ detailData.priority }}</div>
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
