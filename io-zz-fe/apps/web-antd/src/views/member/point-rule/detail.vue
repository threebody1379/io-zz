<script setup lang="ts">
import type {
  EnableStatus,
  MemberPointRuleConfigField,
  MemberPointRuleDirection,
  MemberPointRuleDTO,
  MemberPointRuleType,
  WebOption,
} from '#/api/member';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getMemberPointRuleDetailApi,
  getMemberPointRuleDirectionOptions,
  getMemberPointRuleStatusOptions,
  getMemberPointRuleTypeOptions,
} from '#/api/member';
import { formatDateTime } from '#/utils/time';

import { POINT_RULE_CONFIG_FIELD_LABELS } from './config-fields';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<MemberPointRuleDTO | null>(null);
const loading = ref(false);
const directionOptions = ref<WebOption[]>([]);
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

function directionText(direction?: MemberPointRuleDirection) {
  return (
    directionOptions.value.find((item) => item.code === direction)?.name ?? direction ?? '-'
  );
}

function typeText(type?: MemberPointRuleType) {
  return typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-';
}

function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

/** 当前规则类型的配置字段元数据（用于有序展示配置项） */
const configFields = computed<MemberPointRuleConfigField[]>(() => {
  const type = typeOptions.value.find((item) => item.code === detailData.value?.type);
  const fields = type?.ext?.fields;
  return Array.isArray(fields) ? (fields as MemberPointRuleConfigField[]) : [];
});

/** 配置字段中文名 */
function configFieldLabel(type: MemberPointRuleType | undefined, field: MemberPointRuleConfigField) {
  return (
    POINT_RULE_CONFIG_FIELD_LABELS[`${type}.${field.name}`] ??
    `${field.name}（${field.type}）`
  );
}

/** 配置值展示（未配置显示 -） */
function configValue(field: MemberPointRuleConfigField) {
  const value = detailData.value?.config?.[field.name];
  return value === undefined || value === null ? '-' : String(value);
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
      detailData.value = await getMemberPointRuleDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMemberPointRuleDirectionOptions().then((options) => {
  directionOptions.value = options;
});
getMemberPointRuleTypeOptions().then((options) => {
  typeOptions.value = options;
});
getMemberPointRuleStatusOptions().then((options) => {
  statusOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">规则信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">规则编码</div>
          <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">规则名称</div>
          <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">规则类型</div>
          <div class="mt-1 break-all text-sm">{{ typeText(detailData.type) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">积分方向</div>
          <div class="mt-1">
            <Tag :color="detailData.direction === 'EARN' ? 'success' : 'error'">
              {{ directionText(detailData.direction) }}
            </Tag>
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">状态</div>
          <div class="mt-1">
            <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(detailData.status) }}
            </Tag>
          </div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">规则说明</div>
          <div class="mt-1 break-all text-sm">{{ detailData.description || '-' }}</div>
        </div>
      </div>
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">规则配置</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div v-for="field in configFields" :key="field.name">
          <div class="text-xs text-muted-foreground">
            {{ configFieldLabel(detailData.type, field) }}
          </div>
          <div class="mt-1 break-all text-sm">{{ configValue(field) }}</div>
        </div>
        <div v-if="!configFields.length" class="col-span-2 text-sm text-muted-foreground">
          暂无配置
        </div>
      </div>
    </section>

    <div v-if="detailData" class="my-5 border-t border-dashed border-border"></div>

    <section v-if="detailData">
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
  </Spin>
</template>
