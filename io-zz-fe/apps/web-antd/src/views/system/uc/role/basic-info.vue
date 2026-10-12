<script setup lang="ts">
import type { DataScopeType, EnableStatus, RoleDTO } from '#/api';

import { computed } from 'vue';

import { Tag } from 'ant-design-vue';

import { DATA_SCOPE_OPTIONS, ENABLE_STATUS_OPTIONS } from '#/api';

/** 需要在各权限维护页顶部展示的角色基本信息（不含需额外请求的上级角色名等） */
const props = defineProps<{
  role?: RoleDTO;
}>();

/** 是否为超级管理员 */
const isSuperAdmin = computed(
  () => props.role?.features?.includes('SUPER_ADMIN') ?? false,
);

/** 状态 → 文本 */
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
</script>

<template>
  <div v-if="role" class="card-box p-4">
    <div class="mb-3 flex items-center gap-2">
      <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
      <span class="text-sm font-semibold">角色信息</span>
    </div>
    <div class="grid grid-cols-2 gap-x-6 gap-y-4">
      <div class="col-span-2">
        <div class="text-xs text-muted-foreground">角色名称</div>
        <div class="mt-1 flex flex-wrap items-center gap-2 text-sm">
          <span>{{ role.name }}</span>
          <Tag v-if="isSuperAdmin" color="gold">超级管理员</Tag>
        </div>
      </div>
      <div>
        <div class="text-xs text-muted-foreground">角色编码</div>
        <div class="mt-1 break-all text-sm">{{ role.code || '-' }}</div>
      </div>
      <div>
        <div class="text-xs text-muted-foreground">数据范围</div>
        <div class="mt-1 text-sm">{{ dataScopeText(role.dataScope) }}</div>
      </div>
      <div>
        <div class="text-xs text-muted-foreground">状态</div>
        <div class="mt-1">
          <template v-if="role.status">
            <Tag :color="role.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(role.status) }}
            </Tag>
          </template>
          <template v-else>-</template>
        </div>
      </div>
      <div>
        <div class="text-xs text-muted-foreground">排序优先级</div>
        <div class="mt-1 text-sm">{{ role.priority ?? '-' }}</div>
      </div>
    </div>
  </div>
</template>
