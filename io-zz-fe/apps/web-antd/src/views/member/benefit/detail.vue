<script setup lang="ts">
import type {
  MemberBenefitDTO,
  MemberBenefitSource,
  MemberBenefitStatus,
  MemberBenefitType,
  WebOption,
} from '#/api/member';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getMemberBenefitDetailApi,
  getMemberBenefitSourceOptions,
  getMemberBenefitStatusOptions,
  getMemberBenefitTypeOptions,
  getMemberDetailApi,
} from '#/api/member';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<MemberBenefitDTO | null>(null);
const memberName = ref('');
const loading = ref(false);
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);
const sourceOptions = ref<WebOption[]>([]);

const STATUS_COLOR: Record<string, string> = {
  AVAILABLE: 'success',
  CANCELED: 'error',
  EXHAUSTED: 'warning',
  EXPIRED: 'default',
  FROZEN: 'processing',
};

const ACTION_TEXT: Record<string, string> = {
  CREATE: '发放',
  STATUS_CHANGE: '状态变更',
  UPDATE: '变更',
  USE: '核销/使用',
};

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function typeText(type?: MemberBenefitType) {
  return optionText(typeOptions.value, type);
}

function statusText(status?: MemberBenefitStatus) {
  return optionText(statusOptions.value, status);
}

function sourceText(source?: MemberBenefitSource) {
  return optionText(sourceOptions.value, source);
}

function countText(record: MemberBenefitDTO) {
  const used = record.usedCount ?? 0;
  const limit = record.totalCount ?? 0;
  return limit > 0 ? `${used} / ${limit}` : `${used} / 不限`;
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
      const detail = await getMemberBenefitDetailApi(id, true, true);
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

getMemberBenefitTypeOptions().then((options) => {
  typeOptions.value = options;
});
getMemberBenefitStatusOptions().then((options) => {
  statusOptions.value = options;
});
getMemberBenefitSourceOptions().then((options) => {
  sourceOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">权益信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">权益编码</div>
          <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">权益名称</div>
          <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">权益类型</div>
          <div class="mt-1 text-sm">{{ typeText(detailData.type) }}</div>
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
          <div class="text-xs text-muted-foreground">关联规则</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.rule?.name || detailData.rule?.code || '-' }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">使用次数</div>
          <div class="mt-1 text-sm">{{ countText(detailData) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">发放来源</div>
          <div class="mt-1 text-sm">{{ sourceText(detailData.source) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">来源单号</div>
          <div class="mt-1 break-all text-sm">{{ detailData.sourceNo || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">发放时间</div>
          <div class="mt-1 text-sm">{{ formatDateTime(detailData.grantTime) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">生效时间</div>
          <div class="mt-1 text-sm">{{ formatDateTime(detailData.effectiveTime) }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">失效时间</div>
          <div class="mt-1 text-sm">
            {{ detailData.expireTime ? formatDateTime(detailData.expireTime) : '长期有效' }}
          </div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">
            权益配置快照（发放时固化，改规则不影响已发放权益）
          </div>
          <div
            v-if="detailData.config && Object.keys(detailData.config).length"
            class="mt-1 grid grid-cols-2 gap-x-6 gap-y-2"
          >
            <div v-for="(value, key) in detailData.config" :key="key">
              <span class="text-xs text-muted-foreground">{{ key }}</span>
              <span class="ml-2 break-all text-sm">{{
                value === null ? '-' : String(value)
              }}</span>
            </div>
          </div>
          <div v-else class="mt-1 text-sm text-muted-foreground">暂无配置</div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">摘要</div>
          <div class="mt-1 break-all text-sm">{{ detailData.summary || '-' }}</div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">备注</div>
          <div class="mt-1 break-all text-sm">{{ detailData.remark || '-' }}</div>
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
            <div class="flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
              <span>{{ formatDateTime(log.logTime || log.createTime) }}</span>
              <span>{{ ACTION_TEXT[log.action ?? ''] ?? log.action ?? '-' }}</span>
              <span v-if="log.fromStatus || log.toStatus">
                {{ statusText(log.fromStatus as MemberBenefitStatus) }} →
                {{ statusText(log.toStatus as MemberBenefitStatus) }}
              </span>
            </div>
            <div class="mt-1 break-all text-sm">{{ log.content || '-' }}</div>
          </div>
        </div>
      </section>
    </template>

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
