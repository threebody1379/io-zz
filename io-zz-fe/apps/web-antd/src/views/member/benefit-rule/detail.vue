<script setup lang="ts">
import type {
  MemberBenefitGrantType,
  MemberBenefitRuleDTO,
  MemberBenefitType,
} from '#/api/member';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getMemberBenefitRuleDetailApi,
  getMemberBenefitRuleGrantTypeOptions,
  getMemberBenefitRuleStatusOptions,
  getMemberBenefitRuleTypeOptions,
} from '#/api/member';
import { getStoreListApi } from '#/api';
import { formatDateTime } from '#/utils/time';

import {
  BENEFIT_RULE_CONFIG_FIELD_LABELS,
  configFieldLabel,
} from './config-fields';

const props = defineProps<{
  /** 规则ID */
  id?: number;
}>();

const detailData = ref<MemberBenefitRuleDTO | null>(null);
const loading = ref(false);
const typeOptions = ref<{ code: string; name: string }[]>([]);
const grantTypeOptions = ref<{ code: string; name: string }[]>([]);
const statusOptions = ref<{ code: string; name: string }[]>([]);
/** 门店ID → 名称（config.storeId 展示用） */
const storeNames = ref<Record<number, string>>({});

const configEntries = computed(() => {
  const config = detailData.value?.config ?? {};
  return Object.entries(config)
    .filter(
      ([, value]) => value !== null && value !== undefined && value !== '',
    )
    .map(([key, value]) => ({
      key,
      label: configFieldLabel(key),
      value:
        key === 'storeId'
          ? (storeNames.value[Number(value)] ?? `门店#${value}`)
          : String(value),
    }));
});

function typeText(type?: MemberBenefitType) {
  return (
    typeOptions.value.find((item) => item.code === type)?.name ?? type ?? '-'
  );
}

function grantTypeText(grantType?: MemberBenefitGrantType) {
  return (
    grantTypeOptions.value.find((item) => item.code === grantType)?.name ??
    grantType ??
    '-'
  );
}

function statusText(status?: string) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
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
      detailData.value = await getMemberBenefitRuleDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMemberBenefitRuleTypeOptions().then((options) => {
  typeOptions.value = options;
});
getMemberBenefitRuleGrantTypeOptions().then((options) => {
  grantTypeOptions.value = options;
});
getMemberBenefitRuleStatusOptions().then((options) => {
  statusOptions.value = options;
});

/** 配置里出现门店ID时补一次门店名称（仅展示用） */
getStoreListApi({ storeType: 'OFFLINE' })
  .then((stores) => {
    storeNames.value = Object.fromEntries(
      stores.filter((store) => store.id).map((store) => [store.id, store.name]),
    );
  })
  .catch(() => {
    storeNames.value = {};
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
          <div class="text-xs text-muted-foreground">权益类型</div>
          <div class="mt-1 text-sm">
            <Tag color="blue">{{ typeText(detailData.type) }}</Tag>
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">发放方式</div>
          <div class="mt-1 text-sm">
            {{ grantTypeText(detailData.grantType) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">有效天数</div>
          <div class="mt-1 text-sm">
            {{
              detailData.validDays && detailData.validDays > 0
                ? `${detailData.validDays} 天`
                : '长期有效'
            }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">次数上限</div>
          <div class="mt-1 text-sm">
            {{
              detailData.useLimit && detailData.useLimit > 0
                ? `${detailData.useLimit} 次`
                : '不限次数'
            }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">状态</div>
          <div class="mt-1 text-sm">
            <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
              {{ statusText(detailData.status) }}
            </Tag>
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">创建时间</div>
          <div class="mt-1 text-sm">
            {{ formatDateTime(detailData.createTime) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">修改时间</div>
          <div class="mt-1 text-sm">
            {{ formatDateTime(detailData.modifyTime) }}
          </div>
        </div>
      </div>

      <div class="mt-5 mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">规则配置</span>
      </div>
      <div
        v-if="configEntries.length > 0"
        class="grid grid-cols-2 gap-x-6 gap-y-4"
      >
        <div v-for="item in configEntries" :key="item.key">
          <div class="text-xs text-muted-foreground">
            {{
              BENEFIT_RULE_CONFIG_FIELD_LABELS[item.key] ? item.label : item.key
            }}
          </div>
          <div class="mt-1 break-all text-sm">{{ item.value }}</div>
        </div>
      </div>
      <div v-else class="text-sm text-muted-foreground">该规则无配置项</div>

      <div class="mt-5 mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">规则说明</span>
      </div>
      <div class="break-all text-sm">{{ detailData.description || '-' }}</div>
    </section>
  </Spin>
</template>
