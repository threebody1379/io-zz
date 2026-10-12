<script lang="ts" setup>
import { onMounted, ref } from 'vue';

import { AnalysisChartCard } from '@vben/common-ui';

import { Button, Spin } from 'ant-design-vue';

import { getRssFeedUrl } from '#/api';
import { formatDateTime } from '#/utils/time';

/**
 * RSS 订阅源代理前缀（可选，见 .env 的 VITE_RSS_PROXY_PREFIX）
 * 浏览器直连外部订阅源会被 CORS 拦截，配置后经同域代理转发；留空表示直连
 */
const RSS_PROXY_PREFIX: string = import.meta.env.VITE_RSS_PROXY_PREFIX ?? '';

/** 订阅源中一条新闻（解析 RSS2 item / Atom entry） */
interface RssFeedItem {
  /** 标题 */
  title: string;
  /** 原文链接 */
  link: string;
  /** 发布时间（RFC822 / ISO，字符串原样保留便于解析） */
  pubDate?: string;
  /** 摘要（纯文本，标签/实体已剥离） */
  description?: string;
}

/** 订阅源地址（取自前端通用配置字典 WorkSpaceWeightRss） */
const feedUrl = ref('');
/** 订阅源站点标题 */
const feedTitle = ref('');
/** 新闻列表 */
const items = ref<RssFeedItem[]>([]);
const loading = ref(false);
/** 加载错误信息（空字符串表示无错误） */
const errorMessage = ref('');

/**
 * 计算实际请求地址：同源（相对路径或当前域）或未配代理前缀时直连，
 * 否则把源地址编码后交给同域代理转发（绕开浏览器跨域限制）
 */
function resolveRequestUrl(source: string): string {
  if (!RSS_PROXY_PREFIX) {
    return source;
  }
  try {
    const url = new URL(source, window.location.origin);
    if (url.origin === window.location.origin) {
      return source;
    }
  } catch {
    return source;
  }
  return `${RSS_PROXY_PREFIX}${encodeURIComponent(source)}`;
}

/** 移除富文本/HTML 标签与空格，只保留纯文本（内部 div 解析可解码实体） */
function toPlainText(html?: string): string {
  if (!html) {
    return '';
  }
  const holder = document.createElement('div');
  holder.innerHTML = html;
  return (holder.textContent ?? '').replace(/\s+/g, ' ').trim();
}

/** 拉取并解析 RSS/Atom 文本 */
function parseFeedXml(xml: string): void {
  const doc = new DOMParser().parseFromString(xml, 'text/xml');
  if (doc.querySelector('parsererror')) {
    throw new Error('订阅源不是有效的 RSS/Atom 文档');
  }
  // 站点标题：RSS <channel><title> / Atom <feed><title>
  const channelTitle = doc
    .querySelector('channel > title, feed > title')
    ?.textContent?.trim();
  feedTitle.value = channelTitle || '';

  const list: RssFeedItem[] = [];
  doc.querySelectorAll('item, entry').forEach((node) => {
    const title = node.querySelector('title')?.textContent?.trim() ?? '';
    // 链接：RSS2 <link>url</link>；Atom <link href="url"/>
    const linkEl = node.querySelector('link');
    const link =
      linkEl?.getAttribute('href')?.trim() || linkEl?.textContent?.trim() || '';
    const pubDate =
      node.querySelector('pubDate, published, updated')?.textContent?.trim() ??
      undefined;
    const rawDesc =
      node.querySelector('description, content, summary')?.textContent ??
      undefined;
    if (!title && !link) {
      return;
    }
    list.push({
      description: toPlainText(rawDesc),
      link,
      pubDate,
      title,
    });
  });
  // 按发布时间倒序（无时间/解析失败的排最后），最多展示 8 条
  list.sort(
    (a, b) =>
      new Date(b.pubDate ?? 0).getTime() - new Date(a.pubDate ?? 0).getTime(),
  );
  items.value = list.slice(0, 8);
}

/** 订阅条目时间展示（无法解析时不显示） */
function itemDate(item: RssFeedItem): string {
  if (!item.pubDate) {
    return '';
  }
  const time = new Date(item.pubDate).getTime();
  return Number.isNaN(time) ? '' : formatDateTime(time);
}

/** 加载订阅源：先取配置地址，再拉取解析新闻 */
async function loadFeed(): Promise<void> {
  if (loading.value) {
    return;
  }
  loading.value = true;
  errorMessage.value = '';
  try {
    if (!feedUrl.value) {
      const url = await getRssFeedUrl();
      if (!url) {
        throw new Error('未配置 RSS 订阅源（WorkSpaceWeightRss）');
      }
      feedUrl.value = url;
    }
    const response = await fetch(resolveRequestUrl(feedUrl.value), {
      credentials: 'omit',
      headers: {
        Accept:
          'application/rss+xml, application/atom+xml, application/xml, text/xml, */*',
      },
    });
    if (!response.ok) {
      throw new Error(`订阅源请求失败（HTTP ${response.status}）`);
    }
    parseFeedXml(await response.text());
  } catch (error) {
    errorMessage.value =
      error instanceof Error ? error.message : '订阅加载失败';
    items.value = [];
  } finally {
    loading.value = false;
  }
}

onMounted(() => {
  loadFeed();
});
</script>

<template>
  <AnalysisChartCard class="mt-5" :title="feedTitle || 'RSS 订阅'">
    <Spin :spinning="loading">
      <ul v-if="items.length" class="divide-y divide-border" role="list">
        <li
          v-for="(item, index) in items"
          :key="`${index}-${item.title || item.link}`"
          class="py-3.5"
        >
          <div class="flex items-baseline justify-between gap-x-3">
            <a
              v-if="item.link"
              :href="item.link"
              class="min-w-0 truncate text-sm/5 font-medium hover:underline"
              :title="item.title"
              target="_blank"
              rel="noreferrer"
            >
              {{ item.title }}
            </a>
            <span
              v-else
              class="min-w-0 truncate text-sm/5 font-medium"
              :title="item.title"
            >
              {{ item.title }}
            </span>
            <span
              v-if="itemDate(item)"
              class="shrink-0 text-xs/5 text-muted-foreground/80"
            >
              {{ itemDate(item) }}
            </span>
          </div>
          <p
            v-if="item.description"
            class="mt-0.5 truncate text-xs/5 text-muted-foreground"
            :title="item.description"
          >
            {{ item.description }}
          </p>
        </li>
      </ul>
      <div
        v-else-if="!loading && !errorMessage"
        class="flex flex-col items-center justify-center py-8 text-center"
      >
        <p class="text-sm text-muted-foreground">暂无订阅更新</p>
      </div>
      <div
        v-else-if="errorMessage"
        class="flex flex-col items-center justify-center gap-2 py-8 text-center"
      >
        <p class="text-sm text-muted-foreground">{{ errorMessage }}</p>
        <Button size="small" type="link" @click="loadFeed">重试</Button>
      </div>
    </Spin>
    <div
      v-if="items.length"
      class="mt-2 border-t border-dashed border-border pt-2 text-right"
    >
      <Button size="small" type="link" :loading="loading" @click="loadFeed">
        刷新
      </Button>
    </div>
  </AnalysisChartCard>
</template>
