<script setup lang="ts">
import type { MdmPostDTO, WebOption } from '#/api';

import { onMounted, ref, watch } from 'vue';

import { formatDateTime } from '@vben/utils';

import { Tag } from 'ant-design-vue';

import {
  getMdmPostDetailApi,
  getMdmPostStatusOptions,
} from '#/api';

const props = defineProps<{ id?: number }>();
const detail = ref<MdmPostDTO>();
const statusOptions = ref<WebOption[]>([]);

function statusText(code?: string) {
  return code ? (statusOptions.value.find((item) => item.code === code)?.name ?? code) : '-';
}
function statusColor(code?: string) {
  return code === 'ENABLE' ? 'success' : code === 'DISABLE' ? 'error' : 'default';
}

async function loadData() {
  if (props.id === undefined) {
    detail.value = undefined;
    return;
  }
  detail.value = await getMdmPostDetailApi(props.id, { needCategory: true });
}

watch(() => props.id, loadData);
onMounted(async () => {
  statusOptions.value = await getMdmPostStatusOptions();
  await loadData();
});
</script>

<template>
  <div v-if="detail" class="space-y-5">
    <section>
      <div class="mb-3 border-l-4 border-primary bg-primary/5 px-3 py-2 font-semibold">基本信息</div>
      <div class="grid grid-cols-2 gap-x-8 gap-y-3 border-b border-dashed pb-4">
        <div><span class="text-muted-foreground">岗位编码：</span>{{ detail.code || '-' }}</div>
        <div><span class="text-muted-foreground">岗位名称：</span>{{ detail.name || '-' }}</div>
        <div><span class="text-muted-foreground">岗位分类：</span>{{ detail.category?.name || '-' }}</div>
        <div>
          <span class="text-muted-foreground">状态：</span>
          <Tag :color="statusColor(detail.status)">{{ statusText(detail.status) }}</Tag>
        </div>
        <div><span class="text-muted-foreground">排序：</span>{{ detail.priority ?? 0 }}</div>
      </div>
    </section>

    <section>
      <div class="mb-3 border-l-4 border-primary bg-primary/5 px-3 py-2 font-semibold">系统信息</div>
      <div class="grid grid-cols-2 gap-x-8 gap-y-3">
        <div><span class="text-muted-foreground">创建人：</span>{{ detail.creator || '-' }}</div>
        <div><span class="text-muted-foreground">创建时间：</span>{{ formatDateTime(detail.createTime) }}</div>
        <div><span class="text-muted-foreground">修改人：</span>{{ detail.modifier || '-' }}</div>
        <div><span class="text-muted-foreground">修改时间：</span>{{ formatDateTime(detail.modifyTime) }}</div>
      </div>
    </section>
  </div>
</template>
