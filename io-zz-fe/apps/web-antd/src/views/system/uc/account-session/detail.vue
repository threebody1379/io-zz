<script setup lang="ts">
import type { AccountSessionDTO, WebOption } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getAccountSessionDetailApi,
  getAccountSessionLoginOsOptions,
  getAccountSessionLoginTypeOptions,
  getAccountSessionStatusOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

/** 需要展示详情的会话 ID，undefined 时抽屉内容为空 */
const props = defineProps<{
  id?: number;
}>();

/** 字典下拉选项（web-options 缓存，含内置兜底） */
const statusOptions = ref<WebOption[]>([]);
const loginTypeOptions = ref<WebOption[]>([]);
const loginOsOptions = ref<WebOption[]>([]);
const detailData = ref<null | AccountSessionDTO>(null);
const loading = ref(false);

/** 枚举 code → 字典中文文本 */
function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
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
      detailData.value = await getAccountSessionDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('登录日志详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getAccountSessionStatusOptions().then((options) => {
  statusOptions.value = options;
});
getAccountSessionLoginTypeOptions().then((options) => {
  loginTypeOptions.value = options;
});
getAccountSessionLoginOsOptions().then((options) => {
  loginOsOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 会话信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">会话信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">用户名</div>
            <div class="mt-1 break-all text-sm">{{ detailData.accountName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">账号 ID</div>
            <div class="mt-1 break-all text-sm">{{ detailData.accountId ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">应用名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.appName || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <Tag
                :color="detailData.status === 'LOGGED_IN' ? 'success' : 'default'"
              >
                {{ optionText(statusOptions, detailData.status) }}
              </Tag>
            </div>
          </div>
        </div>
      </section>

      <!-- 登录信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">登录信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">登录方式</div>
            <div class="mt-1 break-all text-sm">
              {{ optionText(loginTypeOptions, detailData.loginType) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">登录平台</div>
            <div class="mt-1 break-all text-sm">
              {{ optionText(loginOsOptions, detailData.loginOs) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">登录 IP</div>
            <div class="mt-1 break-all text-sm">{{ detailData.loginIp || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">登录版本</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.loginVersion || '-' }}
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">登录时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.loginTime) }}
            </div>
          </div>
        </div>
      </section>

      <!-- 刷新 / 退出信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">刷新 / 退出信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">刷新次数</div>
            <div class="mt-1 break-all text-sm">{{ detailData.refreshTimes ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">最近刷新 IP</div>
            <div class="mt-1 break-all text-sm">{{ detailData.refreshIp || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">最近刷新平台</div>
            <div class="mt-1 break-all text-sm">
              {{ optionText(loginOsOptions, detailData.refreshOs) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">最近刷新版本</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.refreshVersion || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">最近刷新时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.refreshTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">退出时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.logoutTime) }}
            </div>
          </div>
        </div>
      </section>

      <!-- 系统信息 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">系统信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">会话 ID</div>
            <div class="mt-1 break-all text-sm">{{ detailData.id }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">创建人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.creator || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">创建时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.createTime) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.modifier || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="mt-1 break-all text-sm">
              {{ formatDateTime(detailData.modifyTime) }}
            </div>
          </div>
        </div>
      </section>
    </div>
  </Spin>
</template>
