<script setup lang="ts">
import type { ResourceType } from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  DATA_SCOPE_OPTIONS,
  ENABLE_STATUS_OPTIONS,
  RESOURCE_TYPE_OPTIONS,
  getMdmOrgTreeApi,
  getRoleDetailApi,
  getRoleTreeApi,
  type DataScopeType,
  type EnableStatus,
  type ResourceDTO,
  type RoleDTO,
} from '#/api';
import { normalizeOrgIds } from '#/utils/org';
import { formatDateTime } from '#/utils/time';

/** 需要展示详情的角色 ID，undefined 时抽屉内容为空 */
const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | RoleDTO>(null);
const loading = ref(false);

/** 角色树节点 map（用于展示上级角色名称） */
const roleNameById = ref(new Map<number, string>());
/** 组织树节点 map（用于展示 CUSTOM 数据范围选中的部门名称） */
const orgNameById = ref(new Map<number, string>());

/** 角色状态 → 文本 */
function statusText(status?: EnableStatus) {
  return (
    ENABLE_STATUS_OPTIONS.find((item) => item.code === status)?.name ?? status ?? '-'
  );
}

/** 数据范围 → 文本 */
function dataScopeText(scope?: DataScopeType) {
  return (
    DATA_SCOPE_OPTIONS.find((item) => item.code === scope)?.name ?? scope ?? '-'
  );
}

/** 是否为超级管理员 */
const isSuperAdmin = computed(
  () => detailData.value?.features?.includes('SUPER_ADMIN') ?? false,
);

/** CUSTOM 数据范围选中的部门名称（保留未命中 ID 以便排查） */
const dataScopeOrgText = computed<string>(() => {
  // 后端可能返回 {value,label} 对象，统一归一化为数字 ID 再取名称
  const orgIds = normalizeOrgIds(detailData.value?.dataScopeOrgIds);
  if (!orgIds?.length) {
    return '-';
  }
  return orgIds
    .map((id) => orgNameById.value.get(id) ?? `#${id}`)
    .join('、');
});

/** 资源类型 → 标签色 */
function typeColor(type?: ResourceType) {
  switch (type) {
    case 'M': {
      return 'green';
    }
    case 'C': {
      return 'blue';
    }
    case 'F': {
      return 'orange';
    }
    default: {
      return 'default';
    }
  }
}

/** 资源类型 → 文本 */
function typeName(type?: ResourceType) {
  return (
    RESOURCE_TYPE_OPTIONS.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}

/** 平铺收集树节点 ID → 名称 */
function fillNameMap(
  nodes: { children?: unknown[]; id: number; name: string }[],
  map: Map<number, string>,
) {
  for (const node of nodes) {
    map.set(node.id, node.name);
    fillNameMap((node.children ?? []) as never, map);
  }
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
      // 详情需带出已授权资源列表（needResources=true）
      detailData.value = await getRoleDetailApi(id, { needResources: true });
      // 并发加载辅助数据：上级角色名称 + 自定义数据范围的组织名称
      const [roleTree, orgTree] = await Promise.all([
        getRoleTreeApi({ limitSize: 1000 }).catch(() => []),
        getMdmOrgTreeApi().catch(() => []),
      ]);
      roleNameById.value = new Map();
      fillNameMap(roleTree as never, roleNameById.value);
      orgNameById.value = new Map();
      fillNameMap(orgTree as never, orgNameById.value);
    } catch {
      detailData.value = null;
      message.error('角色详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 平铺资源的资源列表（RoleDTO.resources 由后端平铺返回） */
const resources = computed<ResourceDTO[]>(() => detailData.value?.resources ?? []);
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 角色信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">角色信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">角色名称</div>
            <div class="mt-1 flex flex-wrap items-center gap-2 text-sm">
              <span>{{ detailData.name }}</span>
              <Tag v-if="isSuperAdmin" color="gold">超级管理员</Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">角色编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">上级角色</div>
            <div class="mt-1 break-all text-sm">
              {{ roleNameById.get(detailData.parentId as number) ?? '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <template v-if="detailData.status">
                <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
                  {{ statusText(detailData.status) }}
                </Tag>
              </template>
              <template v-else>-</template>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">排序优先级</div>
            <div class="mt-1 text-sm">{{ detailData.priority ?? '-' }}</div>
          </div>
        </div>
      </section>

      <!-- 权限信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">权限信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">数据范围</div>
            <div class="mt-1 flex flex-wrap items-center gap-1 text-sm">
              <template v-if="detailData.dataScope === 'CUSTOM'">
                <Tag color="purple">{{ dataScopeText(detailData.dataScope) }}</Tag>
                <span class="break-all">{{ dataScopeOrgText }}</span>
              </template>
              <template v-else>
                {{ dataScopeText(detailData.dataScope) }}
              </template>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">菜单权限</div>
            <div class="mt-1">
              <template v-if="resources.length">
                <div class="flex flex-wrap gap-1">
                  <Tag
                    v-for="resource in resources"
                    :key="resource.id"
                    :color="typeColor(resource.resourceType)"
                  >
                    {{ resource.name }}
                    <span class="opacity-70">
                      （{{ typeName(resource.resourceType) }}）
                    </span>
                  </Tag>
                </div>
              </template>
              <template v-else>-</template>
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
