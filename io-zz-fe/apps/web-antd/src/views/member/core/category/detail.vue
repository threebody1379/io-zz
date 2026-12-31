<script setup lang="ts">
import type { MemberCategoryDTO, MemberCategoryTreeNode } from '#/api/member';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getMemberCategoryDetailApi,
  getMemberCategoryTreeApi,
} from '#/api/member';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<MemberCategoryDTO | null>(null);
const loading = ref(false);
const categoryTree = ref<MemberCategoryTreeNode[]>([]);

const flatCategories = computed<MemberCategoryTreeNode[]>(() => {
  const result: MemberCategoryTreeNode[] = [];
  const walk = (nodes: MemberCategoryTreeNode[]) => {
    nodes.forEach((node) => {
      result.push(node);
      walk(node.children ?? []);
    });
  };
  walk(categoryTree.value);
  return result;
});

const parentName = computed(() => {
  const parentId = detailData.value?.parentId;
  if (parentId === undefined || parentId === null) return '-';
  return flatCategories.value.find((item) => item.id === parentId)?.name ?? '-';
});

function statusText(status?: string) {
  if (status === 'ENABLE') return '启用';
  if (status === 'DISABLE') return '禁用';
  return status || '-';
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
      const [detail, tree] = await Promise.all([
        getMemberCategoryDetailApi(id),
        getMemberCategoryTreeApi({ limitSize: 2000 }).catch(() => []),
      ]);
      detailData.value = detail;
      categoryTree.value = tree;
    } catch {
      detailData.value = null;
      message.error('分类详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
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
          <div class="mt-1 break-all text-sm">{{ parentName }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">排序</div>
          <div class="mt-1 break-all text-sm">{{ detailData.priority ?? 0 }}</div>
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
  </Spin>
</template>
