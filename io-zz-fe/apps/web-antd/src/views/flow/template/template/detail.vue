<script setup lang="ts">
import type {
  CategoryTreeNode,
  MdmOrgTreeNode,
  StartScope,
  TemplateDTO,
  TemplateFeature,
  TemplateStatus,
} from '#/api';

import { ref, watch } from 'vue';

import { Spin, Tag } from 'ant-design-vue';

import { formatDateTime } from '#/utils/time';

import {
  getCategoryTreeApi,
  getFormListApi,
  getMdmOrgTreeApi,
  getStartScopeOptions,
  getTemplateDetailApi,
  getTemplateStatusOptions,
  getAccountPageApi,
} from '#/api';

/** 详情 ID，undefined 时清空 */
const props = defineProps<{
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<null | TemplateDTO>(null);

/** 状态下拉选项（标签文本/颜色） */
const statusOptions = ref<{ code: string; name: string }[]>([]);
/** 可发起数据范围选项 */
const startScopeOptions = ref<{ code: string; name: string }[]>([]);

/** 分类ID → 名称（树加载失败不阻塞详情展示） */
const categoryNameMap = ref<Map<number, string>>(new Map());

/** 关联表单名称 */
const formName = ref<string>('');

/** 自定义数据范围名称列表（组织/用户，按 startScope 反查） */
const dataScopeNames = ref<string[]>([]);

/** 状态 → 标签色 */
function statusColor(status?: TemplateStatus) {
  if (status === 'ENABLED') {
    return 'success';
  }
  if (status === 'DISABLED') {
    return 'error';
  }
  return 'default';
}

/** 状态 → 文本 */
function statusText(status?: TemplateStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-'
  );
}

/** 可发起数据范围 → 文本 */
function startScopeText(scope?: StartScope) {
  return (
    startScopeOptions.value.find((item) => item.code === scope)?.name ?? scope ?? '-'
  );
}

/** 特性位 → 文本 */
function featureText(feature: TemplateFeature) {
  if (feature === 'SYSTEM_ONLY') {
    return '只能系统发起';
  }
  return feature;
}

/** 分类名称反查（加载全量树建 Map） */
async function loadCategoryName() {
  try {
    const tree = await getCategoryTreeApi({ limitSize: 1000 });
    const nameMap = new Map<number, string>();
    const walk = (nodes: CategoryTreeNode[]) => {
      nodes.forEach((node) => {
        nameMap.set(node.id, node.name);
        walk(node.children ?? []);
      });
    };
    walk(tree);
    categoryNameMap.value = nameMap;
  } catch {
    categoryNameMap.value = new Map();
  }
}

/** 关联表单名称反查 */
async function loadFormName(formId: number) {
  try {
    const forms = await getFormListApi({ ids: [formId], limitSize: 1 });
    formName.value = forms[0]?.name ?? '-';
  } catch {
    formName.value = '-';
  }
}

/** 自定义数据范围名称反查：CUSTOM_ORG 查组织树、CUSTOM_USER 查用户 */
async function loadDataScopeNames(
  startScope: StartScope | undefined,
  dataScopeIds: number[],
) {
  dataScopeNames.value = [];
  try {
    if (startScope === 'CUSTOM_ORG') {
      const tree = await getMdmOrgTreeApi();
      const nameMap = new Map<number, string>();
      const walk = (nodes: MdmOrgTreeNode[]) => {
        nodes.forEach((node) => {
          nameMap.set(node.id, node.name);
          walk(node.children ?? []);
        });
      };
      walk(tree);
      dataScopeNames.value = dataScopeIds.map((id) => nameMap.get(id) ?? `#${id}`);
      return;
    }
    if (startScope === 'CUSTOM_USER') {
      const pageData = await getAccountPageApi({
        ids: dataScopeIds,
        page: 1,
        pageSize: 100,
      });
      const nameMap = new Map<number, string>();
      (pageData.records ?? []).forEach((user) =>
        nameMap.set(user.id, user.nickName || user.accountName),
      );
      dataScopeNames.value = dataScopeIds.map(
        (id) => nameMap.get(id) ?? `#${id}`,
      );
    }
  } catch {
    dataScopeNames.value = dataScopeIds.map((id) => `#${id}`);
  }
}

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    categoryNameMap.value = new Map();
    formName.value = '';
    dataScopeNames.value = [];
    try {
      if (id === undefined || !Number.isInteger(id) || id <= 0) {
        return;
      }
      const detail = await getTemplateDetailApi(id as number);
      detailData.value = detail;

      const tasks: Promise<void>[] = [];
      if (detail.categoryId) {
        tasks.push(loadCategoryName());
      }
      if (detail.formId) {
        tasks.push(loadFormName(detail.formId));
      }
      if (
        (detail.startScope === 'CUSTOM_ORG' ||
          detail.startScope === 'CUSTOM_USER') &&
        detail.dataScopeIds?.length
      ) {
        tasks.push(loadDataScopeNames(detail.startScope, detail.dataScopeIds));
      }
      await Promise.all(tasks);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

Promise.all([getTemplateStatusOptions(), getStartScopeOptions()])
  .then(([statuses, startScopes]) => {
    statusOptions.value = statuses;
    startScopeOptions.value = startScopes;
  })
  .catch(() => {
    // 字典加载失败时使用兜底文本，不阻塞详情展示
  });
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
            <div class="text-xs text-muted-foreground">流程名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">流程编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">所属分类</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.categoryId ? categoryNameMap.get(detailData.categoryId) || '-' : '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">关联表单</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.formId ? formName || '-' : '未关联' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">流程管理员</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.ownerName || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">可发起范围</div>
            <div class="mt-1 break-all text-sm">
              {{ startScopeText(detailData.startScope) }}
            </div>
          </div>
          <div v-if="dataScopeNames.length > 0">
            <div class="text-xs text-muted-foreground">自定义范围</div>
            <div class="mt-1 break-all text-sm">
              {{ dataScopeNames.join('、') }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">版本</div>
            <div class="mt-1 break-all text-sm">{{ detailData.version ?? 1 }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">排序</div>
            <div class="mt-1 break-all text-sm">{{ detailData.priority ?? 0 }}</div>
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
            <div class="text-xs text-muted-foreground">流程定义ID</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.flowableDefId || '未部署' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">流程设计</div>
            <div class="mt-1">
              <Tag :color="detailData.bpmnXml ? 'success' : 'default'">
                {{ detailData.bpmnXml ? '已设计' : '未设计' }}
              </Tag>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">流程说明</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.description || '-' }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <!-- 流程特性 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">流程特性</span>
        </div>
        <div v-if="detailData.features?.length">
          <Tag v-for="feature in detailData.features" :key="feature" color="blue">
            {{ featureText(feature) }}
          </Tag>
        </div>
        <div v-else class="text-sm text-muted-foreground">无</div>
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
