<script setup lang="ts">
/**
 * 发起流程页（OA 协同办公式布局）
 * @description 进入页面先查询全量流程分类（左侧树）与已发布的流程（右侧宫格），
 * 点击流程后在抽屉中填写申请标题与关联表单，提交启动 Flowable 流程实例。
 * 已发布流程取 /instance/startable：已启用 + 已发布 + 非「只能系统发起」。
 */
import type { CategoryTreeNode, InstanceDTO, TemplateDTO } from '#/api';

import { computed, onMounted, ref } from 'vue';

import { IconifyIcon } from '@vben/icons';
import { useUserStore } from '@vben/stores';

import {
  Button,
  Card,
  Col,
  Drawer,
  Empty,
  Row,
  Space,
  Spin,
  Tree,
} from 'ant-design-vue';

import {
  getCategoryTreeApi,
  getInstanceListApi,
  getStartableTemplatesApi,
} from '#/api';

import StartForm from './start-form.vue';

/** 「最近使用」节点key（与分类ID（数字）区分） */
const RECENT_KEY = 'recent';

/** 宫格图标底色配色（按流程ID取模，稳定不跳变） */
const TILE_STYLES = [
  'bg-blue-50 text-blue-500',
  'bg-emerald-50 text-emerald-500',
  'bg-orange-50 text-orange-500',
  'bg-violet-50 text-violet-500',
  'bg-cyan-50 text-cyan-500',
  'bg-rose-50 text-rose-500',
  'bg-teal-50 text-teal-500',
  'bg-amber-50 text-amber-500',
] as const;

/** 分类树节点字段映射（对齐 CategoryTreeNode） */
const treeFieldNames = { children: 'children', key: 'id', title: 'name' };

/**
 * 左侧分类树节点
 * @description 分类树 + 置顶的「最近使用」虚拟节点；id 为分类ID（数字）或 RECENT_KEY，
 * key 为补齐 antd Tree DataNode 约束的冗余字段（运行时以 fieldNames.key='id' 为准）
 */
type CategoryTreeOption = Omit<CategoryTreeNode, 'children' | 'id'> & {
  children?: CategoryTreeOption[];
  id: number | string;
  key: number | string;
};

/** 分类树 → 树节点数据（递归补齐 key） */
function toTreeOptions(nodes: CategoryTreeNode[]): CategoryTreeOption[] {
  return nodes.map((node) => ({
    ...node,
    children: node.children?.length ? toTreeOptions(node.children) : undefined,
    key: node.id,
  }));
}

const userStore = useUserStore();

/** 当前登录用户ID（最近使用按发起人过滤） */
const currentPersonId = computed(() => Number(userStore.userInfo?.personId ?? 0));

const loading = ref(false);

/** 全量流程分类树 */
const categoryTree = ref<CategoryTreeNode[]>([]);

/** 分类ID → 名称（树一次性全量加载后建 Map 反查） */
const categoryNameMap = ref<Map<number, string>>(new Map());

/** 已发布的流程（可发起） */
const publishedTemplates = ref<TemplateDTO[]>([]);

/** 最近使用：按当前用户最近发起的实例排序（仅保留仍在可发起集合内的流程） */
const recentTemplates = ref<TemplateDTO[]>([]);

/** 左侧分类树数据（「最近使用」置顶，其余为全量分类树） */
const treeData = computed<CategoryTreeOption[]>(() => {
  const recent: CategoryTreeOption[] = recentTemplates.value.length
    ? [{ children: [], id: RECENT_KEY, key: RECENT_KEY, name: '最近使用' }]
    : [];
  return [...recent, ...toTreeOptions(categoryTree.value)];
});

/** 展开的节点key（默认全展开） */
const expandedKeys = ref<(number | string)[]>([]);

/** 当前选中的节点key（分类ID 或 RECENT_KEY） */
const selectedKey = ref<number | string>('');

/** ---------- 发起抽屉 ---------- */
const startOpen = ref(false);
/** 待发起的流程模板 */
const startTemplate = ref<null | TemplateDTO>(null);
/** 表单实例：抽屉底栏按钮通过它提交 */
const startFormRef = ref<InstanceType<typeof StartForm>>();

/** 当前分类下的已发布流程（选中父分类时含全部子孙分类） */
const visibleTemplates = computed<TemplateDTO[]>(() => {
  if (selectedKey.value === RECENT_KEY) {
    return recentTemplates.value;
  }
  const categoryId = Number(selectedKey.value);
  if (!Number.isInteger(categoryId) || categoryId <= 0) {
    return [];
  }
  const ids = new Set(collectCategoryIds(categoryId));
  return publishedTemplates.value.filter(
    (item) => item.categoryId != null && ids.has(item.categoryId),
  );
});

/** 右侧宫格标题 */
const currentCategoryName = computed(() => {
  if (selectedKey.value === RECENT_KEY) {
    return '最近使用';
  }
  const categoryId = Number(selectedKey.value);
  if (!Number.isInteger(categoryId) || categoryId <= 0) {
    return '流程';
  }
  return categoryNameMap.value.get(categoryId) ?? '流程';
});

/** 宫格空态文案 */
const emptyDescription = computed(() => {
  if (selectedKey.value === RECENT_KEY) {
    return '暂无最近使用的流程';
  }
  if (categoryTree.value.length === 0) {
    return '暂无可发起的流程，请先在「流程定义」中设计并发布流程';
  }
  return '该分类下暂无已发布的流程';
});

/** 模板图标 → iconify 名称（URL 图标交由 img 渲染） */
function templateIcon(icon?: string): string {
  if (!icon) {
    return 'lucide:file-text';
  }
  if (icon.includes(':')) {
    return icon;
  }
  return `lucide:${icon}`;
}

/** 是否为图片URL图标（模板 icon 支持「图标名」或「URL」两种写法） */
function isImageIcon(icon?: string): boolean {
  return !!icon && /^(https?:)?\/\//.test(icon);
}

/** 宫格底色（按流程ID取模，同一流程颜色稳定） */
function tileClass(item: TemplateDTO): string {
  return TILE_STYLES[(item.id ?? 0) % TILE_STYLES.length] ?? TILE_STYLES[0];
}

/** 递归建分类ID → 名称映射 */
function walkTree(nodes: CategoryTreeNode[]) {
  nodes.forEach((node) => {
    categoryNameMap.value.set(node.id, node.name);
    if (node.children?.length) {
      walkTree(node.children);
    }
  });
}

/** 收集某分类及其全部子孙分类ID（选中父分类时展示整棵子树下的流程） */
function collectCategoryIds(categoryId: number): number[] {
  const findNode = (
    nodes: CategoryTreeNode[],
  ): CategoryTreeNode | undefined => {
    for (const node of nodes) {
      if (node.id === categoryId) {
        return node;
      }
      const hit = node.children?.length ? findNode(node.children) : undefined;
      if (hit) {
        return hit;
      }
    }
    return undefined;
  };
  const ids: number[] = [];
  const walk = (node?: CategoryTreeNode) => {
    if (!node) {
      return;
    }
    ids.push(node.id);
    node.children?.forEach(walk);
  };
  walk(findNode(categoryTree.value));
  return ids;
}

/** 收集全部节点key（分类数量有限，默认全展开便于浏览） */
function collectExpandKeys(): (number | string)[] {
  const keys: (number | string)[] = [];
  if (recentTemplates.value.length > 0) {
    keys.push(RECENT_KEY);
  }
  const walk = (nodes: CategoryTreeNode[]) => {
    nodes.forEach((node) => {
      keys.push(node.id);
      if (node.children?.length) {
        walk(node.children);
      }
    });
  };
  walk(categoryTree.value);
  return keys;
}

/** 加载最近使用的流程（按当前用户最近发起的实例排序） */
async function loadRecentTemplates() {
  if (!currentPersonId.value) {
    recentTemplates.value = [];
    return;
  }
  try {
    const instances = await getInstanceListApi({
      applicantPersonId: currentPersonId.value,
      limitSize: 10,
    });
    // 实例列表无默认排序，前端按发起时间倒序去重取模板ID
    const orderedIds = [
      ...new Set(
        instances
          .slice()
          .sort(
            (a: InstanceDTO, b: InstanceDTO) =>
              String(b.startTime ?? '').localeCompare(String(a.startTime ?? '')) ||
              (b.id ?? 0) - (a.id ?? 0),
          )
          .map((item) => item.templateId)
          .filter((id): id is number => !!id),
      ),
    ];
    recentTemplates.value = orderedIds
      .map((id) => publishedTemplates.value.find((item) => item.id === id))
      .filter((item): item is TemplateDTO => !!item);
  } catch {
    // 错误提示由请求层统一处理，最近使用加载失败不阻塞主流程
    recentTemplates.value = [];
  }
}

/** 进入页面：先查全量流程分类，再查已发布的流程，最后补最近使用 */
async function loadData() {
  loading.value = true;
  try {
    categoryTree.value = await getCategoryTreeApi({ limitSize: 1000 });
    walkTree(categoryTree.value);
    publishedTemplates.value = await getStartableTemplatesApi();
    await loadRecentTemplates();
    expandedKeys.value = collectExpandKeys();
    // 默认选中首个根分类；无分类时回退「最近使用」
    selectedKey.value =
      categoryTree.value[0]?.id ??
      (recentTemplates.value.length ? RECENT_KEY : '');
  } finally {
    loading.value = false;
  }
}

/** 点击分类树节点 */
function handleTreeSelect(keys: (number | string)[]) {
  if (keys.length) {
    selectedKey.value = keys[0] ?? '';
  }
}

/** 展开/收起变化 */
function handleTreeExpand(keys: (number | string)[]) {
  expandedKeys.value = [...keys];
}

/** 打开发起抽屉 */
function openStart(template: TemplateDTO) {
  startTemplate.value = template;
  startOpen.value = true;
}

/** 底栏提交：校验与提交由表单组件内部完成，成功后由其 emit success 关闭抽屉 */
async function handleStartSave() {
  await startFormRef.value?.submit();
}

/** 提交成功：关闭抽屉并刷新最近使用 */
async function handleStartSuccess() {
  startOpen.value = false;
  startTemplate.value = null;
  await loadRecentTemplates();
}

function handleStartCancel() {
  startOpen.value = false;
  startTemplate.value = null;
}

onMounted(() => {
  loadData();
});
</script>

<template>
  <div class="h-full p-4">
    <Row :gutter="16" class="h-full">
      <!-- 左侧流程分类树 -->
      <Col :span="5" class="h-full">
        <Card class="flow-start-card h-full" title="流程分类">
          <Spin :spinning="loading">
            <Tree
              v-if="treeData.length > 0"
              block-node
              :expanded-keys="expandedKeys"
              :field-names="treeFieldNames"
              :selected-keys="selectedKey === '' ? [] : [selectedKey]"
              :tree-data="treeData"
              @expand="handleTreeExpand"
              @select="handleTreeSelect"
            >
              <!-- ant-design-vue 4.2 的 titleRender 未实现，自定义节点标题用 #title 插槽 -->
              <template #title="node">
                <span class="flex items-center gap-2">
                  <IconifyIcon
                    v-if="node.id === RECENT_KEY"
                    class="text-sm"
                    icon="lucide:clock"
                  />
                  <span>{{ node.name }}</span>
                </span>
              </template>
            </Tree>
            <Empty v-else description="暂无流程分类" />
          </Spin>
        </Card>
      </Col>

      <!-- 右侧已发布流程宫格 -->
      <Col :span="19" class="h-full">
        <Card class="flow-start-card h-full" :title="currentCategoryName">
          <template #extra>
            <span class="text-text-tertiary">
              共 {{ visibleTemplates.length }} 个流程
            </span>
          </template>
          <Spin :spinning="loading">
            <div
              v-if="visibleTemplates.length > 0"
              class="grid grid-cols-2 gap-6 sm:grid-cols-3 md:grid-cols-4 xl:grid-cols-5"
            >
              <div
                v-for="item in visibleTemplates"
                :key="item.id"
                class="flex cursor-pointer flex-col items-center gap-2"
                @click="openStart(item)"
              >
                <div
                  class="flex h-14 w-14 items-center justify-center rounded-xl transition-shadow hover:shadow-md"
                  :class="tileClass(item)"
                >
                  <img
                    v-if="isImageIcon(item.icon)"
                    :src="item.icon"
                    alt=""
                    class="h-7 w-7 rounded object-contain"
                  />
                  <IconifyIcon v-else :icon="templateIcon(item.icon)" class="text-2xl" />
                </div>
                <span class="text-center text-sm leading-5">
                  {{ item.name }}
                </span>
              </div>
            </div>
            <Empty v-else :description="emptyDescription" />
          </Spin>
        </Card>
      </Col>
    </Row>

    <!-- 发起抽屉：填写申请标题与表单 -->
    <Drawer
      v-model:open="startOpen"
      destroy-on-close
      placement="right"
      title="发起流程"
      width="680px"
    >
      <StartForm
        v-if="startOpen"
        ref="startFormRef"
        :template="startTemplate"
        @success="handleStartSuccess"
      />
      <template #footer>
        <Space class="flex w-full justify-end">
          <Button :disabled="!!startFormRef?.saving" @click="handleStartCancel">
            取消
          </Button>
          <Button
            :loading="!!startFormRef?.saving"
            type="primary"
            @click="handleStartSave"
          >
            提交
          </Button>
        </Space>
      </template>
    </Drawer>
  </div>
</template>

<style scoped>
/* 左右分栏卡片：头部固定，body 区域滚动 */
.flow-start-card {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.flow-start-card :deep(.ant-card-body) {
  flex: 1 1 auto;
  min-height: 0;
  overflow: auto;
}
</style>
