<script setup lang="ts">
import type {
  CouponConfigField,
  CouponGrantType,
  CouponTemplateDTO,
  CouponTemplateType,
  EnableStatus,
  WebOption,
} from '#/api/member';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getCouponGrantTypeOptions,
  getCouponTemplateDetailApi,
  getCouponTemplateStatusOptions,
  getCouponTemplateTypeOptions,
} from '#/api/member';
import { formatDateTime } from '#/utils/time';

import {
  COUPON_CONFIG_FIELDS_BY_TYPE,
  couponConfigFieldLabel,
} from '../coupon/config-fields';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<CouponTemplateDTO | null>(null);
const loading = ref(false);
const typeOptions = ref<WebOption[]>([]);
const grantTypeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function typeText(type?: CouponTemplateType) {
  return optionText(typeOptions.value, type);
}

function grantTypeText(grantType?: CouponGrantType) {
  return optionText(grantTypeOptions.value, grantType);
}

function statusText(status?: EnableStatus) {
  return optionText(statusOptions.value, status);
}

/** 当前类型的配置字段元数据，用于有序展示 config */
const configFields = computed<CouponConfigField[]>(() => {
  const type = typeOptions.value.find(
    (item) => item.code === detailData.value?.type,
  );
  const fields = type?.ext?.fields;
  if (Array.isArray(fields) && fields.length > 0) {
    return fields as CouponConfigField[];
  }
  return (
    COUPON_CONFIG_FIELDS_BY_TYPE[
      detailData.value?.type as CouponTemplateType
    ] ?? []
  );
});

function configValue(field: CouponConfigField) {
  const value = detailData.value?.config?.[field.name];
  return value === undefined || value === null || value === ''
    ? '-'
    : String(value);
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
      detailData.value = await getCouponTemplateDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getCouponTemplateTypeOptions().then((options) => {
  typeOptions.value = options;
});
getCouponGrantTypeOptions().then((options) => {
  grantTypeOptions.value = options;
});
getCouponTemplateStatusOptions().then((options) => {
  statusOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">模板信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">模板编码</div>
          <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">模板名称</div>
          <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">券类型</div>
          <div class="mt-1 break-all text-sm">
            {{ typeText(detailData.type) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">发放方式</div>
          <div class="mt-1 break-all text-sm">
            {{ grantTypeText(detailData.grantType) }}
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
        <div>
          <div class="text-xs text-muted-foreground">已发放数量</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.issuedCount ?? 0 }}
          </div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">模板说明</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.description || '-' }}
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
        <span class="text-sm font-semibold">发放规则</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">发行总量</div>
          <div class="mt-1 break-all text-sm">
            {{
              detailData.totalCount && detailData.totalCount > 0
                ? detailData.totalCount
                : '不限'
            }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">每人限领</div>
          <div class="mt-1 break-all text-sm">
            {{
              detailData.perMemberLimit && detailData.perMemberLimit > 0
                ? detailData.perMemberLimit
                : '不限'
            }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">有效天数</div>
          <div class="mt-1 break-all text-sm">
            {{
              detailData.validDays && detailData.validDays > 0
                ? detailData.validDays
                : '长期有效'
            }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">可发放开始时间</div>
          <div class="mt-1 break-all text-sm">
            {{ formatDateTime(detailData.grantStartTime) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">可发放结束时间</div>
          <div class="mt-1 break-all text-sm">
            {{ formatDateTime(detailData.grantEndTime) }}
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
        <span class="text-sm font-semibold">券配置</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div v-for="field in configFields" :key="field.name">
          <div class="text-xs text-muted-foreground">
            {{ couponConfigFieldLabel(detailData.type, field) }}
          </div>
          <div class="mt-1 break-all text-sm">{{ configValue(field) }}</div>
        </div>
        <div
          v-if="!configFields.length"
          class="col-span-2 text-sm text-muted-foreground"
        >
          暂无配置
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
