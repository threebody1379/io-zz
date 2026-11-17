<script setup lang="ts">
import type { EnableStatus, TicketCategoryDTO, TicketCategoryTreeNode } from '#/api';

import { ref, watch } from 'vue';

import { Spin, Tag } from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import {
  getTicketCategoryDetailApi,
  getTicketCategoryStatusOptions,
  getTicketCategoryTreeApi,
} from '#/api';

const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | TicketCategoryDTO>(null);
const statusOptions = ref<{ code: string; name: string }[]>([]);

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function statusColor(status?: EnableStatus) {
  if (status === 'ENABLE') return 'success';
  if (status === 'DISABLE') return 'error';
  return 'default';
}

/** 上级分类名称：加载全量树建 Map 反查，失败不阻塞详情 */
async function loadParentName(parentId: number): Promise<string> {
  try {
    const tree = await getTicketCategoryTreeApi({ limitSize: 1000 });
    const nameMap = new Map<number, string>();
    const walk = (nodes: TicketCategoryTreeNode[]) => {
      nodes.forEach((node) => {
        nameMap.set(node.id, node.name);
        walk(node.children ?? []);
      });
    };
    walk(tree);
    return nameMap.get(parentId) ?? '-';
  } catch {
    return '-';
  }
}

const parentName = ref<string>('');

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    parentName.value = '';
    try {
      if (id === undefined || !Number.isInteger(id) || id <= 0) return;
      const detail = await getTicketCategoryDetailApi(id);
      detailData.value = detail;
      if (detail.parentId) {
        parentName.value = await loadParentName(detail.parentId);
      }
    } catch {
      /* 错误提示由请求层统一处理 */
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getTicketCategoryStatusOptions().then((options) => {
  statusOptions.value = options;
});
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
            <div class="text-xs text-muted-foreground">分类名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">分类编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">上级分类</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.parentId ? parentName || '-' : '顶级分类' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag :color="statusColor(detailData.status)">{{ statusText(detailData.status) }}</Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">排序</div>
            <div class="mt-1 break-all text-sm">{{ detailData.priority ?? 0 }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">层级路径</div>
            <div class="mt-1 break-all text-sm">{{ detailData.idPath || '-' }}</div>
          </div>
        </div>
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
    </template>
  </Spin>
</template>
