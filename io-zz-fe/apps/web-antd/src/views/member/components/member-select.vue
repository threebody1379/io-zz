<script setup lang="ts">
/**
 * 会员搜索选择框（远程搜索）
 * @description 会员主表下挂载的各子页面（账户/积分/地址/发票）共用：
 * 按昵称远程搜索会员，选中后向父级回传会员ID。
 */
import type { SelectValue } from 'ant-design-vue/es/select';

import type { MemberDTO } from '#/api/member';

import { onMounted, ref, watch } from 'vue';

import { Select } from 'ant-design-vue';

import { getMemberDetailApi, getMemberPageApi } from '#/api/member';

const props = defineProps<{
  /** 是否禁用 */
  disabled?: boolean;
  /** 占位文案 */
  placeholder?: string;
  /** 选中的会员ID */
  value?: number;
}>();

const emit = defineEmits<{
  /** 选中变化（清空时传 undefined） */
  'update:value': [value?: number];
}>();

const loading = ref(false);
const options = ref<{ label: string; value: number }[]>([]);
const keyword = ref('');
/** 远程搜索防抖定时器 */
let searchTimer: ReturnType<typeof setTimeout> | undefined;

/** 会员展示标签：昵称（手机号） */
function memberLabel(member: MemberDTO) {
  const nickname = member.nickname ?? `会员#${member.id}`;
  return member.phone ? `${nickname}（${member.phone}）` : nickname;
}

/** 追加选项（已选中但不在当前结果中的会员用于回显） */
function appendOption(member: MemberDTO) {
  if (!member.id) return;
  if (options.value.some((item) => item.value === member.id)) return;
  options.value = [{ label: memberLabel(member), value: member.id }, ...options.value];
}

async function loadMembers() {
  loading.value = true;
  try {
    const pageData = await getMemberPageApi({
      page: 1,
      pageSize: 20,
      ...(keyword.value ? { nicknameLike: keyword.value } : {}),
    });
    options.value = (pageData.records ?? []).map((item) => ({
      label: memberLabel(item),
      value: item.id,
    }));
  } catch {
    options.value = [];
  } finally {
    loading.value = false;
  }
}

/** 远程搜索（防抖 300ms） */
function handleSearch(value: string) {
  keyword.value = value;
  clearTimeout(searchTimer);
  searchTimer = setTimeout(loadMembers, 300);
}

function handleChange(value: SelectValue) {
  // 单选场景：清空/异常值统一回传 undefined
  emit('update:value', Array.isArray(value) ? undefined : (value as number | undefined));
}

/** 回显已选中的会员（不在当前选项页时按ID拉详情补标签） */
watch(
  () => props.value,
  async (id) => {
    if (id === undefined || id === null) return;
    if (options.value.some((item) => item.value === id)) return;
    try {
      const detail = await getMemberDetailApi(id);
      if (detail) appendOption(detail);
    } catch {
      // 回显失败不阻塞选择，下拉中仍可搜到
    }
  },
  { immediate: true },
);

onMounted(loadMembers);
</script>

<template>
  <Select
    :disabled="disabled"
    :filter-option="false"
    :loading="loading"
    :options="options"
    :placeholder="placeholder ?? '请选择会员'"
    :value="value"
    allow-clear
    show-search
    @change="handleChange"
    @search="handleSearch"
  >
    <template #notFoundContent v-if="loading">搜索中...</template>
  </Select>
</template>
