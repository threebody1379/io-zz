<script setup lang="ts">
import type {
  EnableStatus,
  TemplateDTO,
  TicketCategoryOption,
  TicketTypeDTO,
  WebOption,
} from '#/api';

import { onMounted, ref, watch } from 'vue';

import { Spin, Tag } from 'ant-design-vue';

import {
  getTemplateListApi,
  getTicketCategoryOptions,
  getTicketPriorityOptions,
  getTicketTypeDetailApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const STATUS_OPTIONS: WebOption[] = [
  { code: 'ENABLE', name: '启用' },
  { code: 'DISABLE', name: '禁用' },
];

const DISPATCH_OPTIONS: WebOption[] = [
  { code: 'MANUAL', name: '人工认领' },
  { code: 'LEAST_LOAD', name: '自动分配（最少工单优先）' },
];

const loading = ref(false);
const detailData = ref<null | TicketTypeDTO>(null);
const categoryOptions = ref<TicketCategoryOption[]>([]);
const priorityOptions = ref<WebOption[]>([]);
const templateOptions = ref<TemplateDTO[]>([]);

interface NameOption {
  code?: number | string;
  name?: string;
}

function optText(options: NameOption[], code?: number | string, emptyText = '-') {
  if (code === undefined || code === null || code === '') return emptyText;
  return options.find((item) => item.code === code)?.name || code;
}

function statusText(status?: EnableStatus) {
  return optText(STATUS_OPTIONS, status);
}

function statusColor(status?: EnableStatus) {
  return status === 'ENABLE' ? 'success' : status === 'DISABLE' ? 'error' : 'default';
}

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    try {
      if (id === undefined || !Number.isInteger(id) || id <= 0) return;
      detailData.value = await getTicketTypeDetailApi(id);
    } catch {
      /* 错误提示由请求层统一处理 */
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

onMounted(async () => {
  const [categories, priorities, templates] = await Promise.allSettled([
    getTicketCategoryOptions(),
    getTicketPriorityOptions(),
    getTemplateListApi({ status: 'ENABLED', limitSize: 200 }),
  ]);
  if (categories.status === 'fulfilled') categoryOptions.value = categories.value;
  if (priorities.status === 'fulfilled') priorityOptions.value = priorities.value;
  if (templates.status === 'fulfilled') {
    templateOptions.value = templates.value.filter((item) => !!item.flowableDefId);
  }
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
            <div class="text-xs text-muted-foreground">类型编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">类型名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">归属分类</div>
            <div class="mt-1 break-all text-sm">
              {{ optText(categoryOptions, detailData.categoryId) }}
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
            <div class="mt-1 break-all text-sm">{{ detailData.sort ?? 0 }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">流程模板</div>
            <div class="mt-1 break-all text-sm">
              {{ optText(templateOptions, detailData.flowTemplateCode) }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">类型说明</div>
            <div class="mt-1 whitespace-pre-wrap break-all text-sm">
              {{ detailData.description || '-' }}
            </div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">默认处理配置</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">默认优先级</div>
            <div class="mt-1 break-all text-sm">
              {{ optText(priorityOptions, detailData.defaultPriority) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">默认工作组</div>
            <div class="mt-1 break-all text-sm">{{ detailData.defaultWorkGroupName || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">默认分配策略</div>
            <div class="mt-1 break-all text-sm">
              {{ optText(DISPATCH_OPTIONS, detailData.defaultDispatchStrategy) }}
            </div>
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
