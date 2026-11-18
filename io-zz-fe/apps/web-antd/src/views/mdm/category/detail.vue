<script setup lang="ts">
import type {
  MaterialAttrDTO,
  MaterialCategoryDTO,
  MaterialCategoryTreeNode,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getMaterialAttrListApi,
  getMaterialCategoryDetailApi,
  getMaterialCategoryTreeApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<MaterialCategoryDTO | null>(null);
const loading = ref(false);

/** 全量分类树（用于反查上级分类名称） */
const categoryTree = ref<MaterialCategoryTreeNode[]>([]);
/** 扩展属性定义（用于把绑定关系翻成属性名称） */
const attrList = ref<MaterialAttrDTO[]>([]);

/** 树 → 扁平列表 */
const flatCategories = computed<MaterialCategoryTreeNode[]>(() => {
  const result: MaterialCategoryTreeNode[] = [];
  const walk = (nodes: MaterialCategoryTreeNode[]) => {
    nodes.forEach((node) => {
      result.push(node);
      walk(node.children ?? []);
    });
  };
  walk(categoryTree.value);
  return result;
});

/** 上级分类名称 */
const parentName = computed(() => {
  const parentId = detailData.value?.parentId;
  if (parentId === undefined || parentId === null) {
    return '-';
  }
  return (
    flatCategories.value.find((item) => item.id === parentId)?.name ?? '-'
  );
});

/** 属性 ID → 属性定义 */
const attrMap = computed(() => {
  const map = new Map<number, MaterialAttrDTO>();
  attrList.value.forEach((item) => map.set(item.id, item));
  return map;
});

/** 绑定的属性行（含生效必填的展示文案） */
const boundAttrs = computed(() => {
  return (detailData.value?.attrs ?? []).map((binding) => {
    const attr = attrMap.value.get(binding.attrId);
    const inherited = attr?.isRequired ? '必填' : '非必填';
    let requiredText = `继承（${inherited}）`;
    if (binding.isRequired === true) {
      requiredText = '必填';
    } else if (binding.isRequired === false) {
      requiredText = '非必填';
    }
    return {
      attrId: binding.attrId,
      name: attr?.name ?? `属性#${binding.attrId}`,
      code: attr?.code ?? '-',
      requiredText,
    };
  });
});

/** 状态 → 文本 */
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
      const [detail, tree, attrs] = await Promise.all([
        getMaterialCategoryDetailApi(id, { needAttrs: true }),
        getMaterialCategoryTreeApi({ limitSize: 2000 }).catch(() => []),
        getMaterialAttrListApi({ limitSize: 1000 }).catch(() => []),
      ]);
      detailData.value = detail;
      categoryTree.value = tree;
      attrList.value = attrs;
    } catch {
      detailData.value = null;
      message.error('物料分类详情加载失败');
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

    <div
      v-if="detailData"
      class="my-5 border-t border-dashed border-border"
    ></div>

    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">绑定属性</span>
      </div>
      <div v-if="boundAttrs.length" class="space-y-2">
        <div
          v-for="item in boundAttrs"
          :key="item.attrId"
          class="flex flex-wrap items-center gap-2 rounded border border-border px-3 py-2"
        >
          <span class="text-sm">{{ item.name }}</span>
          <span class="text-xs text-muted-foreground">{{ item.code }}</span>
          <Tag class="ml-auto" :color="item.requiredText === '必填' ? 'orange' : 'default'">
            {{ item.requiredText }}
          </Tag>
        </div>
      </div>
      <div v-else class="text-sm text-muted-foreground">
        未绑定属性（该分类下仅可使用全局属性）
      </div>
    </section>

    <div
      v-if="detailData"
      class="my-5 border-t border-dashed border-border"
    ></div>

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
  </Spin>
</template>
