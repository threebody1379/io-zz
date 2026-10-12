import { computed, ref } from 'vue';

import type { AgentDslDTO } from '#/api';

import { getAgentDslListApi } from '#/api';

/**
 * 智能体列表（供子智能体下拉 / 编码反查名称使用）
 * @description 模块级单例：首次加载后全应用复用，避免每个类型配置组件重复请求。
 */
const agents = ref<AgentDslDTO[]>([]);
const loaded = ref(false);
let loadPromise: Promise<void> | null = null;

export function useAgentList() {
  async function load() {
    if (loaded.value) {
      return;
    }
    if (loadPromise) {
      return loadPromise;
    }
    loadPromise = getAgentDslListApi()
      .then((list) => {
        agents.value = list ?? [];
        loaded.value = true;
      })
      .catch(() => {
        agents.value = [];
      });
    return loadPromise;
  }

  /** AntD Select 选项（label=名称，value=编码） */
  const options = computed(() =>
    agents.value.map((item) => ({
      label: item.name ?? item.code ?? '-',
      value: item.code ?? '',
    })),
  );

  /** 编码 → 智能体明细（查不到返回 undefined，供头像/简介等展示使用） */
  function agentOf(code?: string | null): AgentDslDTO | undefined {
    if (!code) {
      return undefined;
    }
    return agents.value.find((item) => item.code === code);
  }

  /** 编码 → 名称（查不到回退编码本身） */
  function nameOf(code?: string | null): string {
    if (!code) {
      return '-';
    }
    return agentOf(code)?.name ?? code;
  }

  return { agentOf, agents, load, nameOf, options };
}
