<script setup lang="ts">
import type { SnsArticleDTO, SnsArticleStatus, WebOption } from '#/api';

import { onMounted, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getSnsAccountPlatformOptions,
  getSnsArticleDetailApi,
  getSnsArticleStatusOptions,
  SNS_ARTICLE_CONTENT_TYPE_OPTIONS,
  SNS_ARTICLE_STATUS_OPTIONS,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | SnsArticleDTO>(null);
const loading = ref(false);

const platformOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>(SNS_ARTICLE_STATUS_OPTIONS);

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function statusColor(status?: SnsArticleStatus) {
  if (status === 'PUBLISHED') return 'success';
  if (status === 'PUBLISH_FAILED') return 'error';
  if (status === 'PUBLISHING') return 'processing';
  return 'default';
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
      detailData.value = await getSnsArticleDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('文章详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

onMounted(() => {
  getSnsAccountPlatformOptions()
    .then((options) => {
      platformOptions.value = options;
    })
    .catch(() => {
      platformOptions.value = [];
    });
  getSnsArticleStatusOptions()
    .then((options) => {
      statusOptions.value = options;
    })
    .catch(() => {
      statusOptions.value = SNS_ARTICLE_STATUS_OPTIONS;
    });
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">文章信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">标题</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.title || '-' }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">所属账号</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.accountName || '-' }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">平台</div>
          <div class="mt-1 break-all text-sm">
            {{ optionText(platformOptions, detailData.platform) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">正文格式</div>
          <div class="mt-1 break-all text-sm">
            {{
              optionText(
                SNS_ARTICLE_CONTENT_TYPE_OPTIONS,
                detailData.contentType,
              )
            }}
          </div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">封面地址</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.coverUrl || '-' }}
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
        <span class="text-sm font-semibold">发布信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">状态</div>
          <div class="mt-1">
            <Tag :color="statusColor(detailData.status)">
              {{ optionText(statusOptions, detailData.status) }}
            </Tag>
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">平台文章 ID</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.platformArticleId || '-' }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">发布时间</div>
          <div class="mt-1 break-all text-sm">
            {{ formatDateTime(detailData.publishTime) }}
          </div>
        </div>
        <div v-if="detailData.status === 'PUBLISH_FAILED'">
          <div class="text-xs text-muted-foreground">发布失败原因</div>
          <div class="mt-1 break-all text-sm text-red-500">
            {{ detailData.publishError || '-' }}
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
        <span class="text-sm font-semibold">正文</span>
      </div>
      <div class="whitespace-pre-wrap break-all text-sm">
        {{ detailData.content || '-' }}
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
  </Spin>
</template>
