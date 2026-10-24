<script setup lang="ts">
import type {
  EnableStatus,
  MemberAddressDTO,
  MemberDTO,
  WebOption,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getMemberAddressDetailApi,
  getMemberAddressStatusOptions,
  getMemberListApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<MemberAddressDTO | null>(null);
const loading = ref(false);
const statusOptions = ref<WebOption[]>([]);

/** 会员ID → 昵称 */
const memberMap = ref<Record<number, string>>({});

function statusText(status?: EnableStatus) {
  return (
    statusOptions.value.find((item) => item.code === status)?.name ??
    status ??
    '-'
  );
}

function memberText(memberId?: number) {
  if (memberId === undefined || memberId === null) return '-';
  return memberMap.value[memberId] ?? `会员#${memberId}`;
}

/** 所在地区拼接（省/市/区/镇） */
const regionText = computed(() =>
  [
    detailData.value?.province,
    detailData.value?.city,
    detailData.value?.district,
    detailData.value?.town,
  ]
    .filter(Boolean)
    .join(' / '),
);

/** 地区编码拼接（省/市/区/镇，任一为空则跳过） */
const regionCodeText = computed(() =>
  [
    detailData.value?.provinceCode,
    detailData.value?.cityCode,
    detailData.value?.districtCode,
    detailData.value?.townCode,
  ]
    .filter(Boolean)
    .join(' / '),
);

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      return;
    }
    loading.value = true;
    try {
      const detail = await getMemberAddressDetailApi(id);
      detailData.value = detail;
      // 反查会员昵称（失败不阻塞展示）
      if (detail.memberId) {
        try {
          const members: MemberDTO[] = await getMemberListApi({
            ids: [detail.memberId],
          });
          const map: Record<number, string> = {};
          members.forEach((item) => {
            map[item.id] = item.nickname ?? `会员#${item.id}`;
          });
          memberMap.value = map;
        } catch {
          memberMap.value = {};
        }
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

getMemberAddressStatusOptions().then((options) => {
  statusOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">地址信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">会员</div>
          <div class="mt-1 break-all text-sm">
            {{ memberText(detailData.memberId) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">收货人</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.receiverName || '-' }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">收货电话</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.receiverPhone || '-' }}
          </div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">所在地区</div>
          <div class="mt-1 break-all text-sm">{{ regionText || '-' }}</div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">地区编码</div>
          <div class="mt-1 break-all text-sm">{{ regionCodeText || '-' }}</div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">详细地址</div>
          <div class="mt-1 break-all text-sm">
            {{ detailData.detail || '-' }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">默认地址</div>
          <div class="mt-1">
            <Tag v-if="detailData.features?.includes('DEFAULT')" color="gold"
              >默认</Tag
            >
            <span v-else>-</span>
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
