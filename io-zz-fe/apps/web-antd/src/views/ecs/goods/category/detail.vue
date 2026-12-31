<script setup lang="ts">
import type { GoodsCategoryDTO, GoodsCategoryTreeNode } from '#/api';

import { ref, watch } from 'vue';

import { Spin, Tag } from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import { getGoodsCategoryDetailApi, getGoodsCategoryTreeApi } from '#/api';
import AttachmentGallery from '#/components/attachment/AttachmentGallery.vue';

/** 详情 ID，undefined 时清空 */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | GoodsCategoryDTO>(null);

/** 上级分类名称（加载全量树建 Map<id, name> 反查，查不到回退 -） */
const parentName = ref<string>('');

/** 状态 → 标签色 */
function statusColor(status?: GoodsCategoryDTO['status']) {
  if (status === 'ENABLE') {
    return 'success';
  }
  if (status === 'DISABLE') {
    return 'error';
  }
  return 'default';
}

/** 状态 → 文本 */
function statusText(status?: GoodsCategoryDTO['status']) {
  if (status === 'ENABLE') {
    return '启用';
  }
  if (status === 'DISABLE') {
    return '禁用';
  }
  return '-';
}

/** 上级分类名称反查（树加载失败不阻塞详情展示） */
async function loadParentName(parentId: number) {
  try {
    const tree = await getGoodsCategoryTreeApi({ limitSize: 1000 });
    const nameMap = new Map<number, string>();
    const walk = (nodes: GoodsCategoryTreeNode[]) => {
      nodes.forEach((node) => {
        nameMap.set(node.id, node.name);
        walk(node.children ?? []);
      });
    };
    walk(tree);
    parentName.value = nameMap.get(parentId) ?? '-';
  } catch {
    parentName.value = '-';
  }
}

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    parentName.value = '';
    try {
      if (id === undefined || !Number.isInteger(id) || id <= 0) {
        return;
      }
      const detail = await getGoodsCategoryDetailApi(id as number);
      detailData.value = detail;
      if (detail.parentId) {
        await loadParentName(detail.parentId);
      }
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
              <Tag :color="statusColor(detailData.status)">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">排序</div>
            <div class="mt-1 break-all text-sm">{{ detailData.priority ?? 0 }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">图标</div>
            <div class="mt-1">
              <img
                v-if="detailData.icon"
                :src="detailData.icon"
                alt="分类图标"
                class="h-16 w-16 rounded border border-border object-contain"
              />
              <span v-else class="text-sm">-</span>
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
        <AttachmentGallery :items="detailData.attachments" />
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
