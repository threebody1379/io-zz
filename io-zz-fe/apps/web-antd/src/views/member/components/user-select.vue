<script setup lang="ts">
/**
 * 系统用户搜索选择框（远程搜索）
 * @description 会员与 iam 用户（系统登录用户）建立关联时使用：
 * 按用户名/昵称模糊搜索用户，选中后向父级回传用户ID。
 */
import type { SelectValue } from 'ant-design-vue/es/select';

import type { AccountDTO } from '#/api/member';

import { onMounted, ref, watch } from 'vue';

import { Select } from 'ant-design-vue';

import { getAccountPageApi } from '#/api/member';

const props = defineProps<{
  /** 是否禁用 */
  disabled?: boolean;
  /** 占位文案 */
  placeholder?: string;
  /** 选中的用户ID */
  value?: number;
}>();

const emit = defineEmits<{
  /** 选中变化（清空时传 undefined） */
  'update:value': [value?: number];
}>();

/** 单页返回条数 */
const PAGE_SIZE = 20;

const loading = ref(false);
const options = ref<{ label: string; value: number }[]>([]);
const keyword = ref('');
/** 远程搜索防抖定时器 */
let searchTimer: ReturnType<typeof setTimeout> | undefined;

/** 用户展示标签：昵称（用户名） */
function userLabel(user: AccountDTO) {
  const name = user.nickName || user.accountName || `用户#${user.id}`;
  return user.accountName && user.accountName !== name ? `${name}（${user.accountName}）` : name;
}

function toOptions(users: AccountDTO[]) {
  return users
    .filter((user) => typeof user.id === 'number')
    .map((user) => ({ label: userLabel(user), value: user.id as number }));
}

/** 追加选项（已选中但不在当前结果中的用户用于回显） */
function appendOption(user: AccountDTO) {
  if (!user.id) return;
  if (options.value.some((item) => item.value === user.id)) return;
  options.value = [...toOptions([user]), ...options.value];
}

/** 选中项兜底标签（关联的用户已删除时避免选择框显示裸 ID） */
function fallbackOption(id: number) {
  return { label: `用户#${id}（已失效）`, value: id };
}

/** 合并选项：重新加载候选后仍保留当前选中项，避免回显被打断 */
function withSelected(next: { label: string; value: number }[]) {
  const selected = options.value.find((item) => item.value === props.value);
  if (selected && !next.some((item) => item.value === selected.value)) {
    return [selected, ...next];
  }
  return next;
}

/**
 * 加载候选用户
 * @description keyNo 由后端展开为「用户名 或 昵称」的模糊匹配，一次请求即可。
 */
async function loadUsers() {
  loading.value = true;
  try {
    const keywordText = keyword.value.trim();
    const pageData = await getAccountPageApi({
      page: 1,
      pageSize: PAGE_SIZE,
      ...(keywordText ? { keyNo: keywordText } : {}),
    });
    options.value = withSelected(toOptions(pageData.records ?? []));
  } catch {
    options.value = withSelected([]);
  } finally {
    loading.value = false;
  }
}

/** 远程搜索（防抖 300ms） */
function handleSearch(value: string) {
  keyword.value = value;
  clearTimeout(searchTimer);
  searchTimer = setTimeout(loadUsers, 300);
}

function handleChange(value: SelectValue) {
  // 单选场景：清空/异常值统一回传 undefined
  emit('update:value', Array.isArray(value) ? undefined : (value as number | undefined));
}

/** 回显已选中的用户（不在当前选项页时按ID查询补标签） */
watch(
  () => props.value,
  async (id) => {
    if (id === undefined || id === null || id <= 0) return;
    if (options.value.some((item) => item.value === id)) return;
    try {
      const pageData = await getAccountPageApi({ ids: [id], page: 1, pageSize: 1 });
      const user = pageData.records?.[0];
      if (user) {
        appendOption(user);
        return;
      }
    } catch {
      // 查询失败走下方兜底展示，不阻塞选择（下拉中仍可搜到）
    }
    // 关联的用户已不存在（如被删除）时给出占位标签，避免选择框显示裸 ID
    if (!options.value.some((item) => item.value === id)) {
      options.value = [fallbackOption(id), ...options.value];
    }
  },
  { immediate: true },
);

onMounted(loadUsers);
</script>

<template>
  <Select
    :disabled="disabled"
    :filter-option="false"
    :loading="loading"
    :options="options"
    :placeholder="placeholder ?? '请选择系统用户'"
    :value="value"
    allow-clear
    show-search
    @change="handleChange"
    @search="handleSearch"
  >
    <template v-if="loading" #notFoundContent>搜索中...</template>
  </Select>
</template>
