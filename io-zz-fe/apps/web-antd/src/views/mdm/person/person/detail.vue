<script setup lang="ts">
import type {
  EnableStatus,
  GenderType,
  PersonDTO,
  PersonIdType,
  WebOption,
} from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import {
  getPersonDetailApi,
  getPersonGenderOptions,
  getPersonIdTypeOptions,
  getPersonStatusOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | PersonDTO>(null);
const loading = ref(false);
const genderOptions = ref<WebOption[]>([]);
const idTypeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function statusText(status?: EnableStatus) {
  if (status === 'ENABLE') return '启用';
  if (status === 'DISABLE') return '禁用';
  return status || '-';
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
      detailData.value = await getPersonDetailApi(id);
    } catch {
      detailData.value = null;
      message.error('人员详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getPersonGenderOptions().then((options) => {
  genderOptions.value = options;
});
getPersonIdTypeOptions().then((options) => {
  idTypeOptions.value = options;
});
getPersonStatusOptions().then((options) => {
  statusOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <section v-if="detailData">
      <div class="mb-3 flex items-center gap-2">
        <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
        <span class="text-sm font-semibold">基本信息</span>
      </div>
      <div class="grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <div class="text-xs text-muted-foreground">人员编码</div>
          <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">姓名</div>
          <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">性别</div>
          <div class="mt-1 break-all text-sm">
            {{ optionText(genderOptions, detailData.gender as GenderType) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">出生日期</div>
          <div class="mt-1 break-all text-sm">{{ detailData.birthday || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">手机号</div>
          <div class="mt-1 break-all text-sm">{{ detailData.mobile || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">邮箱</div>
          <div class="mt-1 break-all text-sm">{{ detailData.email || '-' }}</div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">证件类型</div>
          <div class="mt-1 break-all text-sm">
            {{ optionText(idTypeOptions, detailData.idType as PersonIdType) }}
          </div>
        </div>
        <div>
          <div class="text-xs text-muted-foreground">证件号码</div>
          <div class="mt-1 break-all text-sm">{{ detailData.idNo || '-' }}</div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">所属组织</div>
          <div class="mt-1 flex flex-wrap items-center gap-1">
            <template v-if="detailData.orgs?.length">
              <Tag v-for="org in detailData.orgs" :key="org.id">
                {{ org.name }}
              </Tag>
            </template>
            <span v-else class="text-sm">-</span>
          </div>
        </div>
        <div class="col-span-2">
          <div class="text-xs text-muted-foreground">岗位</div>
          <div class="mt-1 flex flex-wrap items-center gap-1">
            <template v-if="detailData.posts?.length">
              <Tag v-for="post in detailData.posts" :key="post.id">
                {{ post.name }}
              </Tag>
            </template>
            <span v-else class="text-sm">-</span>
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
          <div class="text-xs text-muted-foreground">备注</div>
          <div class="mt-1 break-all text-sm">{{ detailData.remark || '-' }}</div>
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
  </Spin>
</template>
