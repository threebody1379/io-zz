<script setup lang="ts">
import type { MdmOrgDTO, WebOption } from '#/api';

import { onMounted, ref, watch } from 'vue';

import { formatDateTime } from '@vben/utils';

import { Table, Tag } from 'ant-design-vue';

import {
  getMdmOrgDetailApi,
  getMdmOrgStatusOptions,
  getMdmOrgTypeOptions,
} from '#/api';

const props = defineProps<{ id?: number }>();

const detail = ref<MdmOrgDTO>();
const typeOptions = ref<WebOption[]>([]);
const statusOptions = ref<WebOption[]>([]);

function optionText(options: WebOption[], code?: string) {
  return code ? (options.find((item) => item.code === code)?.name ?? code) : '-';
}
function statusColor(status?: string) {
  return status === 'ENABLE' ? 'success' : status === 'DISABLE' ? 'error' : 'default';
}

async function loadData() {
  if (props.id === undefined) {
    detail.value = undefined;
    return;
  }
  detail.value = await getMdmOrgDetailApi(props.id, { needPosts: true });
}

watch(() => props.id, loadData);
onMounted(async () => {
  const [types, statuses] = await Promise.all([
    getMdmOrgTypeOptions(),
    getMdmOrgStatusOptions(),
  ]);
  typeOptions.value = types;
  statusOptions.value = statuses;
  await loadData();
});
</script>

<template>
  <div v-if="detail" class="space-y-5">
    <section>
      <div class="mb-3 border-l-4 border-primary bg-primary/5 px-3 py-2 font-semibold">基本信息</div>
      <div class="grid grid-cols-2 gap-x-8 gap-y-3 border-b border-dashed pb-4">
        <div><span class="text-muted-foreground">组织编码：</span>{{ detail.code || '-' }}</div>
        <div><span class="text-muted-foreground">组织名称：</span>{{ detail.name || '-' }}</div>
        <div><span class="text-muted-foreground">组织类型：</span>{{ optionText(typeOptions, detail.orgType) }}</div>
        <div>
          <span class="text-muted-foreground">状态：</span>
          <Tag :color="statusColor(detail.status)">
            {{ optionText(statusOptions, detail.status) }}
          </Tag>
        </div>
        <div><span class="text-muted-foreground">上级组织ID：</span>{{ detail.parentId ?? '-' }}</div>
        <div><span class="text-muted-foreground">主管用户ID：</span>{{ detail.leaderId ?? '-' }}</div>
        <div><span class="text-muted-foreground">排序：</span>{{ detail.priority ?? 0 }}</div>
        <div><span class="text-muted-foreground">联系电话：</span>{{ detail.mobile || '-' }}</div>
        <div><span class="text-muted-foreground">邮箱：</span>{{ detail.email || '-' }}</div>
        <div><span class="text-muted-foreground">地址：</span>{{ detail.address || '-' }}</div>
      </div>
    </section>

    <section>
      <div class="mb-3 border-l-4 border-primary bg-primary/5 px-3 py-2 font-semibold">组织岗位</div>
      <Table
        :columns="[
          { title: '岗位编码', dataIndex: 'code', key: 'code' },
          { title: '岗位名称', dataIndex: 'name', key: 'name' },
          { title: '排序', dataIndex: 'priority', key: 'priority' },
        ]"
        :data-source="detail.posts ?? []"
        :pagination="false"
        row-key="id"
        size="small"
      />
    </section>

    <section>
      <div class="mb-3 border-l-4 border-primary bg-primary/5 px-3 py-2 font-semibold">系统信息</div>
      <div class="grid grid-cols-2 gap-x-8 gap-y-3">
        <div><span class="text-muted-foreground">创建人：</span>{{ detail.creator || '-' }}</div>
        <div><span class="text-muted-foreground">创建时间：</span>{{ formatDateTime(detail.createTime) }}</div>
        <div><span class="text-muted-foreground">修改人：</span>{{ detail.modifier || '-' }}</div>
        <div><span class="text-muted-foreground">修改时间：</span>{{ formatDateTime(detail.modifyTime) }}</div>
      </div>
    </section>
  </div>
</template>
