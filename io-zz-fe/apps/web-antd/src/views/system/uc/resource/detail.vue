<script setup lang="ts">
import type { EnableStatus, ResourceDTO, ResourceType, WebOption } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag, Tooltip } from 'ant-design-vue';

import { IconifyIcon } from '@vben/icons';

import {
  RESOURCE_TYPE_OPTIONS,
  getResourceDetailApi,
  getResourceStatusOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

/** 需要展示详情的资源 ID，undefined 时抽屉内容为空 */
const props = defineProps<{
  id?: number;
}>();

/** 资源状态下拉选项（web-options 缓存，含 EnableEnum 内置兜底） */
const statusOptions = ref<WebOption[]>([]);
const detailData = ref<null | ResourceDTO>(null);
const loading = ref(false);

/** 资源状态 → 文本 */
function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-'
  );
}

/** 资源类型 → 文本（目录/菜单/按钮） */
function typeName(type?: ResourceType) {
  return (
    RESOURCE_TYPE_OPTIONS.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}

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

/** 是否为外链（后端特性 EXTERNAL_LINK 启用） */
function isExternalLink(detail: ResourceDTO): boolean {
  return detail.features?.includes('EXTERNAL_LINK') ?? false;
}

/** 路由参数 Map → 展示文本（如 "tab=setting、id=1"） */
function paramsText(params?: null | Record<string, string>): string | undefined {
  if (!params) {
    return undefined;
  }
  const entries = Object.entries(params).filter(([key]) => key);
  if (!entries.length) {
    return undefined;
  }
  return entries.map(([key, value]) => `${key}=${value}`).join('、');
}

/** 图标名 → Iconify 图标名（带默认兜底，同列表页逻辑） */
function normalizeIcon(icon?: string): string {
  if (!icon) {
    return 'lucide:file-text';
  }
  if (icon.includes(':')) {
    return icon;
  }
  const map: Record<string, string> = {
    client: 'lucide:monitor',
    folder: 'lucide:folder',
    home: 'lucide:house',
    lock: 'lucide:lock',
    menu: 'lucide:menu',
    org: 'lucide:building-2',
    post: 'lucide:briefcase',
    role: 'lucide:shield',
    setting: 'lucide:settings',
    user: 'lucide:users',
  };
  return map[icon] ?? `lucide:${icon}`;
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
      detailData.value = await getResourceDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('资源详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getResourceStatusOptions().then((options) => {
  statusOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 资源信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">资源信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">资源名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">资源类型</div>
            <div class="mt-1">
              <Tag :color="typeColor(detailData.resourceType)">
                {{ typeName(detailData.resourceType) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">是否外链</div>
            <div class="mt-1">
              <Tag v-if="isExternalLink(detailData)" color="cyan">外链</Tag>
              <span v-else>否</span>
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
          <div>
            <div class="text-xs text-muted-foreground">图标</div>
            <div class="mt-1 text-sm">
              <template v-if="detailData.icon">
                <Tooltip :title="detailData.icon">
                  <IconifyIcon
                    :icon="normalizeIcon(detailData.icon)"
                    class="text-lg"
                  />
                </Tooltip>
              </template>
              <template v-else>-</template>
            </div>
          </div>
        </div>
      </section>

      <!-- 路由信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">路由信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">路由地址</div>
            <div class="mt-1 break-all text-sm">{{ detailData.path || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">路由参数</div>
            <div class="mt-1 break-all text-sm">
              <template v-if="paramsText(detailData.params)">
                {{ paramsText(detailData.params) }}
              </template>
              <template v-else>-</template>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">权限标识</div>
            <div class="mt-1 break-all text-sm">{{ detailData.permission || '-' }}</div>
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
