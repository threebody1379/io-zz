<script setup lang="ts">
import type {
  EnableStatus,
  MemberCategoryTreeNode,
  MemberDTO,
  MemberSource,
  WebOption,
} from '#/api/member';

import { computed, onMounted, ref, watch } from 'vue';

import { message, Spin, TabPane, Tabs, Tag } from 'ant-design-vue';

import {
  getMemberCategoryTreeApi,
  getMemberDetailApi,
  getMemberSourceOptions,
  getMemberStatusOptions,
} from '#/api/member';
import { formatDateTime } from '#/utils/time';

import MemberAccountTab from './tabs/account-tab.vue';
import MemberAddressTab from './tabs/address-tab.vue';
import MemberBenefitTab from './tabs/benefit-tab.vue';
import MemberInvoiceTab from './tabs/invoice-tab.vue';

/** 会员数据 Tab key */
type MemberDataTab = 'account' | 'address' | 'base' | 'benefit' | 'invoice';

const props = defineProps<{
  id?: number;
  /** 打开时定位的 Tab（列表页「会员数据」入口直接进入对应 Tab），缺省走基本信息 */
  tab?: MemberDataTab;
}>();

const detailData = ref<MemberDTO | null>(null);
const loading = ref(false);
const statusOptions = ref<WebOption[]>([]);
const sourceOptions = ref<WebOption[]>([]);
const categoryNameMap = ref<Map<number, string>>(new Map());

const categoryName = computed(() => {
  const id = detailData.value?.categoryId;
  return id === undefined || id === null ? '-' : (categoryNameMap.value.get(id) ?? '-');
});

const activeTab = ref<MemberDataTab>(props.tab ?? 'base');

// 外部指定 Tab 时同步切换（详情抽屉复用同一实例，仅改 id 也要跟随）
watch(
  () => props.tab,
  (tab) => {
    if (tab) {
      activeTab.value = tab;
    }
  },
);

/** 状态 → 文本 */
function statusText(status?: EnableStatus) {
  return statusOptions.value.find((item) => item.code === status)?.name ?? status ?? '-';
}

function sourceText(source?: MemberSource) {
  return sourceOptions.value.find((item) => item.code === source)?.name ?? source ?? '-';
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
      detailData.value = await getMemberDetailApi(id, true);
    } catch {
      detailData.value = null;
      message.error('详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMemberStatusOptions().then((options) => {
  statusOptions.value = options;
});
getMemberSourceOptions().then((options) => {
  sourceOptions.value = options;
});

onMounted(async () => {
  try {
    const tree = await getMemberCategoryTreeApi({ limitSize: 2000 });
    const nameMap = new Map<number, string>();
    const walk = (nodes: MemberCategoryTreeNode[]) => {
      nodes.forEach((node) => {
        nameMap.set(node.id, node.name);
        walk(node.children ?? []);
      });
    };
    walk(tree);
    categoryNameMap.value = nameMap;
  } catch {
    categoryNameMap.value = new Map();
  }
});
</script>

<template>
  <Spin :spinning="loading">
    <Tabs v-model:active-key="activeTab">
      <!-- 基本信息：会员资料 + 系统信息 -->
      <TabPane key="base" tab="基本信息">
        <section v-if="detailData">
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">会员信息</span>
          </div>
          <div class="grid grid-cols-2 gap-x-6 gap-y-4">
            <div>
              <div class="text-xs text-muted-foreground">昵称</div>
              <div class="mt-1 break-all text-sm">{{ detailData.nickname || '-' }}</div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">手机号</div>
              <div class="mt-1 break-all text-sm">{{ detailData.phone || '-' }}</div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">生日</div>
              <div class="mt-1 break-all text-sm">{{ detailData.birthday || '-' }}</div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">会员分类</div>
              <div class="mt-1 break-all text-sm">{{ categoryName }}</div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">注册来源</div>
              <div class="mt-1 break-all text-sm">{{ sourceText(detailData.source) }}</div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">会员标签</div>
              <div class="mt-1 break-all text-sm">
                <span v-if="!detailData.tags?.length">-</span>
                <span v-else>{{ detailData.tags.join('、') }}</span>
              </div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">登录账号</div>
              <div class="mt-1 break-all text-sm">{{ detailData.user?.accountName || '-' }}</div>
            </div>
            <div>
              <div class="text-xs text-muted-foreground">所属组织</div>
              <div class="mt-1 break-all text-sm">{{ detailData.orgName || '-' }}</div>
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
      </TabPane>

      <!-- 账户：积分 / 余额账户（含交易，流水与冻结记录见账户详情） -->
      <TabPane key="account" tab="账户">
        <MemberAccountTab v-if="detailData" :member-id="detailData.id" />
      </TabPane>

      <!-- 权益：会员持有的权益实例（发放 / 状态与次数维护） -->
      <TabPane key="benefit" tab="权益">
        <MemberBenefitTab v-if="detailData" :member-id="detailData.id" />
      </TabPane>

      <!-- 地址：收货地址 -->
      <TabPane key="address" tab="地址">
        <MemberAddressTab v-if="detailData" :member-id="detailData.id" />
      </TabPane>

      <!-- 发票：发票抬头 -->
      <TabPane key="invoice" tab="发票">
        <MemberInvoiceTab v-if="detailData" :member-id="detailData.id" />
      </TabPane>
    </Tabs>
  </Spin>
</template>
