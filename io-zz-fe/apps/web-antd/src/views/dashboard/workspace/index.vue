<script lang="ts" setup>
import type {
  WorkbenchProjectItem,
  WorkbenchQuickNavItem,
} from '@vben/common-ui';

import type { MenuRecordRaw } from '@vben/types';

import { computed, ref } from 'vue';
import { useRouter } from 'vue-router';

import {
  AnalysisChartCard,
  WorkbenchHeader,
  WorkbenchQuickNav,
} from '@vben/common-ui';
import { preferences } from '@vben/preferences';
import { useAccessStore, useUserStore } from '@vben/stores';
import { openWindow } from '@vben/utils';

import AnalyticsLoginStat from '../analytics/analytics-login-stat.vue';
import AnnounceWidget from './widgets/announce.vue';
import McsMsgLogWidget from './widgets/mcs-msg-log.vue';
import RssWidget from './widgets/rss.vue';

const userStore = useUserStore();

/**
 * 时段问候语
 * @description 按访问时的本地小时数判定：0-11 早上好 / 12-17 下午好 / 18-23 晚上好
 */
const greeting = computed(() => {
  const hour = new Date().getHours();
  if (hour < 12) {
    return '早上好';
  }
  if (hour < 18) {
    return '下午好';
  }
  return '晚上好';
});

/** 随机天气问候语（加载时随机取一条，避免每次重渲染都变化） */
const WEATHER_GREETINGS = [
  '今日晴，20℃ - 32℃，阳光正好，心情也跟着灿烂起来～',
  '今天多云，19℃ - 28℃，出门记得带件薄外套。',
  '小雨淅沥，18℃ - 25℃，适合静下心来专注工作。',
  '阴天微凉，17℃ - 24℃，一杯热茶陪你开启新的一天。',
  '晴转多云，21℃ - 30℃，午后有微风，体感舒适。',
  '艳阳高照，22℃ - 34℃，注意补水防晒哦！',
  '阵雨过后，20℃ - 27℃，空气清新，神清气爽。',
  '今日大风，16℃ - 23℃，记得关好门窗。',
];

const weatherGreeting = ref(
  WEATHER_GREETINGS[Math.floor(Math.random() * WEATHER_GREETINGS.length)],
);

// 快捷导航：取当前用户拥有的资源菜单，按优先级（priority 越小越靠前）排序，最多展示 6 个
const accessStore = useAccessStore();

/** 快捷导航图标配色（循环取用，保持视觉统一） */
const QUICK_NAV_COLORS = [
  '#1fdaca',
  '#bf0c2c',
  '#e18525',
  '#3fb27f',
  '#4daf1bc9',
  '#00d8ff',
];

/**
 * 递归收集菜单叶子节点（无子菜单的可跳转页面，含外链）
 * @description accessMenus 为 MenuRecordRaw 结构，名称/图标/优先级直接挂在
 * 顶层（name / icon / order），外链地址已由 generateMenus 收进 path，故无需再读 meta
 */
interface MenuLeaf {
  icon: string;
  /** 优先级（越小越靠前），来自菜单 order */
  order: number;
  title: string;
  url: string;
}

function collectMenuLeaves(nodes: MenuRecordRaw[]): MenuLeaf[] {
  const leaves: MenuLeaf[] = [];
  for (const node of nodes) {
    if (node.children?.length) {
      leaves.push(...collectMenuLeaves(node.children));
      continue;
    }
    const url = node.path || '';
    if (!url) {
      continue;
    }
    leaves.push({
      icon: node.icon || 'lucide:app-window',
      order: node.order ?? Number.MAX_SAFE_INTEGER,
      title: node.name || '',
      url,
    });
  }
  return leaves;
}

const quickNavItems = computed<WorkbenchQuickNavItem[]>(() =>
  collectMenuLeaves(accessStore.accessMenus)
    // 按优先级升序（越小越靠前），无优先级排末尾
    .toSorted((a, b) => a.order - b.order)
    .slice(0, 6)
    .map((item, index) => ({
      color: QUICK_NAV_COLORS[index % QUICK_NAV_COLORS.length],
      icon: item.icon,
      title: item.title,
      url: item.url,
    })),
);

const router = useRouter();

// 这是一个示例方法，实际项目中需要根据实际情况进行调整
// This is a sample method, adjust according to the actual project requirements
function navTo(nav: WorkbenchProjectItem | WorkbenchQuickNavItem) {
  if (nav.url?.startsWith('http')) {
    openWindow(nav.url);
    return;
  }
  if (nav.url?.startsWith('/')) {
    router.push(nav.url).catch((error) => {
      console.error('Navigation failed:', error);
    });
  } else {
    console.warn(`Unknown URL for navigation item: ${nav.title} -> ${nav.url}`);
  }
}
</script>

<template>
  <div class="p-5">
    <WorkbenchHeader
      :avatar="userStore.userInfo?.avatar || preferences.app.defaultAvatar"
    >
      <template #title>
        {{ greeting }}, {{ userStore.userInfo?.realName }}, 开始您一天的工作吧！
      </template>
      <template #description> {{ weatherGreeting }} </template>
    </WorkbenchHeader>

    <div class="flex flex-col lg:flex-row">
      <div class="mr-4 w-full lg:w-3/5">
        <WorkbenchQuickNav
          :items="quickNavItems"
          title="快捷导航"
          @click="navTo"
        />
        <AnnounceWidget class="mt-5" />
        <McsMsgLogWidget class="mt-5" />
      </div>
      <div class="w-full lg:w-2/5">
        <AnalysisChartCard>
          <AnalyticsLoginStat
            :user-id="
              userStore.userInfo?.userId
                ? Number(userStore.userInfo.userId)
                : undefined
            "
          />
        </AnalysisChartCard>
        <RssWidget class="mt-5" />
      </div>
    </div>
  </div>
</template>
