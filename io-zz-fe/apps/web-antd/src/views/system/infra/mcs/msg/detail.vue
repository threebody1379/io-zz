<script setup lang="ts">
import type {
  McsMsgDTO,
  McsMsgLog,
  McsMsgLogStatus,
  McsMsgStatus,
  McsRuleDTO,
  WebOption,
} from '#/api';

import { computed, ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getMcsMsgDetailApi,
  getMcsMsgLogStatusOptions,
  getMcsMsgStatusOptions,
  getMcsPushTypeOptions,
  getMcsRuleListApi,
  getAccountDetailApi,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | McsMsgDTO>(null);
const loading = ref(false);

const statusOptions = ref<WebOption[]>([]);
const logStatusOptions = ref<WebOption[]>([]);
const pushTypeOptions = ref<WebOption[]>([]);

/** 收件人展示文本（userId -> 用户名，查询失败回退 #id） */
const userNameText = ref('');

/** 来源规则 ID -> 名称（消息规则全量小，list 反查即可） */
const ruleMap = ref<Record<number, string>>({});

const statusMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = {};
  for (const item of statusOptions.value) {
    if (item.code) {
      map[item.code] = item.name;
    }
  }
  return map;
});

const logStatusMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = {};
  for (const item of logStatusOptions.value) {
    if (item.code) {
      map[item.code] = item.name;
    }
  }
  return map;
});

const pushTypeMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = {};
  for (const item of pushTypeOptions.value) {
    if (item.code) {
      map[item.code] = item.name;
    }
  }
  return map;
});

function statusText(status?: McsMsgStatus) {
  if (!status) {
    return '-';
  }
  return statusMap.value[status] ?? status;
}

function statusColor(status?: McsMsgStatus) {
  return status === 'DONE' ? 'success' : 'processing';
}

function logStatusText(status?: McsMsgLogStatus) {
  if (!status) {
    return '-';
  }
  return logStatusMap.value[status] ?? status;
}

function logStatusColor(status?: McsMsgLogStatus) {
  switch (status) {
    case 'CONFIRMED':
      return 'success';
    case 'FAILED':
      return 'error';
    case 'PUSHED':
      return 'processing';
    default:
      return 'default';
  }
}

function pushTypeText(type?: string) {
  if (!type) {
    return '-';
  }
  return pushTypeMap.value[type] ?? type;
}

/** 来源规则展示文本：有规则显示名称，否则表示直发 */
function ruleText(row: McsMsgDTO) {
  if (!row.mcsRuleId) {
    return '直接发送';
  }
  return ruleMap.value[row.mcsRuleId] ?? `规则#${row.mcsRuleId}`;
}

const logs = computed<McsMsgLog[]>(() => detailData.value?.logs ?? []);

const paramsText = computed(() => {
  const params = detailData.value?.params;
  if (!params || !Object.keys(params).length) {
    return '';
  }
  try {
    return JSON.stringify(params, null, 2);
  } catch {
    return String(params);
  }
});

/** 反查收件人名称（详情接口失败不阻塞，回退 #id） */
async function resolveUserName(userId?: number) {
  userNameText.value = '';
  if (userId === undefined || userId === null) {
    return;
  }
  try {
    const user = await getAccountDetailApi(userId);
    userNameText.value = user.nickName || user.accountName || `用户#${userId}`;
  } catch {
    userNameText.value = `用户#${userId}`;
  }
}

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      userNameText.value = '';
      return;
    }
    loading.value = true;
    try {
      const detail = await getMcsMsgDetailApi(id);
      detailData.value = detail;
      await resolveUserName(detail.userId);
    } catch {
      detailData.value = null;
      message.error('消息记录详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getMcsMsgStatusOptions().then((options) => {
  statusOptions.value = options;
});
getMcsMsgLogStatusOptions().then((options) => {
  logStatusOptions.value = options;
});
getMcsPushTypeOptions().then((options) => {
  pushTypeOptions.value = options;
});
/** 规则列表反查（失败不阻塞详情展示） */
getMcsRuleListApi({ limitSize: 300 })
  .then((list: McsRuleDTO[]) => {
    const map: Record<number, string> = {};
    for (const item of list) {
      if (item.id) {
        map[item.id] = item.name ?? item.code ?? '';
      }
    }
    ruleMap.value = map;
  })
  .catch(() => {
    ruleMap.value = {};
  });
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 基本信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基本信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">收件人</div>
            <div class="mt-1 break-all text-sm">
              {{ userNameText || '-' }}
              <span v-if="detailData.userId" class="text-xs text-muted-foreground">
                (ID: {{ detailData.userId }})
              </span>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">来源规则</div>
            <div class="mt-1 break-all text-sm">{{ ruleText(detailData) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">投递状态</div>
            <div class="mt-1 text-sm">
              <Tag :color="statusColor(detailData.status)">
                {{ statusText(detailData.status) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">渠道数</div>
            <div class="mt-1 text-sm">{{ logs.length }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">业务类型</div>
            <div class="mt-1 break-all text-sm">{{ detailData.bizType || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">业务单号</div>
            <div class="mt-1 break-all text-sm">{{ detailData.bizNo || '-' }}</div>
          </div>
        </div>
      </section>

      <!-- 消息内容 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">消息内容</span>
        </div>
        <div class="grid grid-cols-1 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">标题</div>
            <div class="mt-1 break-all text-sm font-medium">{{ detailData.title || '-' }}</div>
          </div>
          <div>
            <div class="mb-1 text-xs text-muted-foreground">正文</div>
            <div class="whitespace-pre-wrap break-all rounded-md bg-muted p-3 font-mono text-xs">
              {{ detailData.content || '-' }}
            </div>
          </div>
        </div>
      </section>

      <!-- 渲染参数 -->
      <template v-if="paramsText">
        <div class="my-5 border-t border-dashed border-border"></div>
        <section>
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">渲染参数</span>
          </div>
          <pre class="whitespace-pre-wrap break-all rounded-md bg-muted p-3 font-mono text-xs">{{
            paramsText
          }}</pre>
        </section>
      </template>

      <!-- 推送渠道日志 -->
      <template v-if="logs.length">
        <div class="my-5 border-t border-dashed border-border"></div>
        <section>
          <div class="mb-3 flex items-center gap-2">
            <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
            <span class="text-sm font-semibold">推送渠道日志</span>
          </div>
          <div class="flex flex-col gap-3">
            <div
              v-for="(log, index) in logs"
              :key="log.id ?? index"
              class="rounded-md border border-border px-3 py-2"
            >
              <div class="flex items-center gap-2">
                <Tag color="blue">{{ pushTypeText(log.pushType) }}</Tag>
                <Tag :color="logStatusColor(log.status)">
                  {{ logStatusText(log.status) }}
                </Tag>
                <span class="text-xs text-muted-foreground">渠道日志 ID：{{ log.id }}</span>
              </div>
              <div class="mt-2 grid grid-cols-2 gap-x-6 gap-y-2 text-sm">
                <div>
                  <span class="text-xs text-muted-foreground">推送时间：</span>
                  <span>{{ formatDateTime(log.pushTime) }}</span>
                </div>
                <div>
                  <span class="text-xs text-muted-foreground">确认时间：</span>
                  <span>{{ formatDateTime(log.confirmTime) }}</span>
                </div>
              </div>
            </div>
          </div>
        </section>
      </template>

      <!-- 系统信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">系统信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">发送人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.creator || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">发送时间</div>
            <div class="mt-1 break-all text-sm">{{ formatDateTime(detailData.createTime) }}</div>
          </div>
        </div>
      </section>
    </div>
  </Spin>
</template>
