<script setup lang="ts">
import type {
  AnnounceDTO,
  AnnounceFeature,
  AnnounceScope,
  AnnounceStatus,
  MdmOrgTreeNode,
  WebOption,
} from '#/api';

import { onMounted, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getAnnounceDetailApi,
  getAnnounceFeatureOptions,
  getAnnounceScopeOptions,
  getAnnounceStatusOptions,
  getMdmOrgTreeApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<AnnounceDTO | null>(null);
const loading = ref(false);

const statusOptions = ref<WebOption[]>([]);
const scopeOptions = ref<WebOption[]>([]);
const featureOptions = ref<WebOption[]>([]);

/** 机构 ID → 名称映射（scope=ORG 时反查范围 ID 名称） */
const orgNameMap = ref<Map<number, string>>(new Map());

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function statusText(status?: AnnounceStatus) {
  return optionText(statusOptions.value, status);
}

function statusColor(status?: AnnounceStatus) {
  return status === 'PUBLISHED'
    ? 'success'
    : status === 'CANCELLED'
      ? 'error'
      : 'default';
}

function scopeText(scope?: AnnounceScope) {
  return optionText(scopeOptions.value, scope);
}

function featureText(feature?: AnnounceFeature) {
  return optionText(featureOptions.value, feature);
}

/** 递归构建机构树 ID→名称映射 */
function buildOrgMap(nodes: MdmOrgTreeNode[], map: Map<number, string>) {
  for (const node of nodes) {
    if (node.id !== undefined) {
      map.set(node.id, node.name);
    }
    if (node.children?.length) {
      buildOrgMap(node.children, map);
    }
  }
}

/** 范围 ID 展示：ORG 反查机构名，USER 直接显示 #ID */
function scopeIdsText(dto: AnnounceDTO): string {
  const ids = dto.scopeIds;
  if (!ids?.length) {
    return '-';
  }
  if (dto.scope === 'ORG') {
    return (
      ids.map((id) => orgNameMap.value.get(id) ?? `#${id}`).join('、') || '-'
    );
  }
  if (dto.scope === 'USER') {
    return ids.map((id) => `#${id}`).join('、');
  }
  return '-';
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
      detailData.value = await getAnnounceDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('公告详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

onMounted(() => {
  getAnnounceStatusOptions().then((options) => {
    statusOptions.value = options;
  });
  getAnnounceScopeOptions().then((options) => {
    scopeOptions.value = options;
  });
  getAnnounceFeatureOptions().then((options) => {
    featureOptions.value = options;
  });
  getMdmOrgTreeApi()
    .then((nodes) => {
      const map = new Map<number, string>();
      buildOrgMap(nodes, map);
      orgNameMap.value = map;
    })
    .catch(() => {});
});
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 基本信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基本信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">公告标题</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.title || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">业务类型</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.bizType || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1 text-sm">
              <Tag :color="statusColor(detailData.status)">{{
                statusText(detailData.status)
              }}</Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">可见范围</div>
            <div class="mt-1 text-sm">
              {{ scopeText(detailData.scope) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">优先级</div>
            <div class="mt-1 text-sm">{{ detailData.priority ?? 0 }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">特性标签</div>
            <div class="mt-1 flex flex-wrap items-center gap-1">
              <Tag v-for="f in detailData.features ?? []" :key="f" color="blue">
                {{ featureText(f) }}
              </Tag>
              <span v-if="!detailData.features?.length" class="text-sm">-</span>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发布时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.publishTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">过期时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.expireTime) }}
            </div>
          </div>
        </div>
      </section>

      <!-- 可见范围 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">可见范围</span>
        </div>
        <div class="grid grid-cols-1 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">范围 ID 明细</div>
            <div class="mt-1 break-all text-sm">
              {{ scopeIdsText(detailData) }}
            </div>
          </div>
        </div>
      </section>

      <!-- 公告内容 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">公告内容</span>
        </div>
        <div
          class="whitespace-pre-wrap break-all rounded-md bg-muted/40 p-3 text-sm leading-relaxed"
        >
          {{ detailData.content || '-' }}
        </div>
      </section>

      <!-- 阅读统计 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">阅读统计</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">阅读量</div>
            <div class="mt-1 text-sm">{{ detailData.viewCount ?? 0 }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">当前用户已读</div>
            <div class="mt-1 text-sm">
              <Tag :color="detailData.viewed ? 'success' : 'default'">
                {{ detailData.viewed ? '已读' : '未读' }}
              </Tag>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">查看日志</div>
            <div class="mt-1 flex flex-col gap-1 text-sm">
              <div
                v-for="log in detailData.viewLogs ?? []"
                :key="log.id"
                class="flex gap-2 text-xs text-muted-foreground"
              >
                <span>用户 #{{ log.userId }}</span>
                <span>{{ formatDateTime(log.viewTime) }}</span>
              </div>
              <span v-if="!detailData.viewLogs?.length" class="text-sm">-</span>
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
    </div>
  </Spin>
</template>
