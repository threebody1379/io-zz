<script setup lang="ts">
import type {
  CouponSource,
  CouponStatus,
  CouponType,
  MemberCouponDTO,
  WebOption,
} from '#/api/member';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getCouponSourceOptions,
  getCouponStatusOptions,
  getCouponTypeOptions,
  getMemberCouponDetailApi,
  getMemberDetailApi,
} from '#/api/member';
import { formatDateTime } from '#/utils/time';

import { couponConfigFieldLabel } from './config-fields';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<MemberCouponDTO | null>(null);
const memberName = ref('');
const loading = ref(false);
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const sourceOptions = ref<WebOption[]>([]);

const STATUS_COLOR: Record<string, string> = {
  AVAILABLE: 'success',
  CANCELED: 'error',
  EXPIRED: 'default',
  FROZEN: 'processing',
  USED: 'warning',
};

const ACTION_TEXT: Record<string, string> = {
  CREATE: '创建/发放',
  DELETE: '删除',
  STATUS_CHANGE: '状态变更',
  UPDATE: '变更',
  USE: '核销/使用',
};

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function typeText(type?: CouponType) {
  return optionText(typeOptions.value, type);
}

function statusText(status?: CouponStatus) {
  return optionText(statusOptions.value, status);
}

function sourceText(source?: CouponSource) {
  return optionText(sourceOptions.value, source);
}

watch(
  () => props.id,
  async (id) => {
    memberName.value = '';
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      return;
    }
    loading.value = true;
    try {
      const detail = await getMemberCouponDetailApi(id, true, true);
      detailData.value = detail;
      if (detail.memberId) {
        getMemberDetailApi(detail.memberId)
          .then((member) => {
            memberName.value = member.nickname ?? `会员#${member.id}`;
          })
          .catch(() => {
            memberName.value = `会员#${detail.memberId}`;
          });
      }
    } catch {
      detailData.value = null;
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getCouponTypeOptions().then((options) => {
  typeOptions.value = options;
});
getCouponStatusOptions().then((options) => {
  statusOptions.value = options;
});
getCouponSourceOptions().then((options) => {
  sourceOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">券信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">券码</div>
          <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">券名称</div>
          <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">券类型</div>
          <div class="mt-1 break-all text-sm">
            {{ typeText(detailData.type) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">状态</div>
          <div class="mt-1">
            <Tag :color="STATUS_COLOR[detailData.status ?? ''] ?? 'default'">
              {{ statusText(detailData.status) }}
            </Tag>
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">所属会员</div>
          <div class="mt-1 break-all text-sm">{{ memberName || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">关联模板</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.template?.name || detailData.template?.code || '-' }}
          </div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">
            券配置快照（发放时固化，改模板不影响已发券）
          </div>
          <div
            v-if="detailData.config && Object.keys(detailData.config).length"
            class="mt-1 grid grid-cols-2 gap-x-6 gap-y-2"
          >
            <div v-for="(value, key) in detailData.config" :key="key">
              <span class="text-xs text-muted-foreground">
                {{
                  couponConfigFieldLabel(detailData.type, {
                    name: key,
                    type: typeof value,
                  })
                }}
              </span>
              <span class="ml-2 text-sm break-all">{{
                value === null ? '-' : String(value)
              }}</span>
            </div>
          </div>
          <div v-else class="mt-1 text-sm text-muted-foreground">暂无配置</div>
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
        <span class="text-sm font-semibold">发放与核销</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">发放来源</div>
          <div class="mt-1 break-all text-sm">
            {{ sourceText(detailData.source) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">来源单号</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.sourceNo || '-' }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">发放时间</div>
          <div class="mt-1 break-all text-sm">
            {{ formatDateTime(detailData.grantTime) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">生效时间</div>
          <div class="mt-1 break-all text-sm">
            {{ formatDateTime(detailData.effectiveTime) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">失效时间</div>
          <div class="mt-1 break-all text-sm">
            {{
              detailData.expireTime
                ? formatDateTime(detailData.expireTime)
                : '长期有效'
            }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">核销时间</div>
          <div class="mt-1 break-all text-sm">
            {{ formatDateTime(detailData.useTime) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">关联订单号</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.orderNo || '-' }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">摘要</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.summary || '-' }}
          </div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">备注</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.remark || '-' }}
          </div>
        </div>
      </div>
    </section>

    <template v-if="detailData?.logs?.length">
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">变更记录</span>
        </div>
        <div class="space-y-3">
          <div
            v-for="log in detailData.logs"
            :key="log.id"
            class="border-l-2 border-primary pl-3"
          >
            <div
              class="flex flex-wrap items-center gap-2 text-xs text-muted-foreground"
            >
              <span>{{ formatDateTime(log.logTime || log.createTime) }}</span>
              <span>{{
                ACTION_TEXT[log.action ?? ''] ?? log.action ?? '-'
              }}</span>
              <span v-if="log.fromStatus || log.toStatus">
                {{ statusText(log.fromStatus as CouponStatus) }} →
                {{ statusText(log.toStatus as CouponStatus) }}
              </span>
            </div>
            <div class="mt-1 break-all text-sm">{{ log.content || '-' }}</div>
          </div>
        </div>
      </section>
    </template>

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
