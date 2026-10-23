<script setup lang="ts">
import type { EnableStatus, OrgDTO } from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Tag } from 'ant-design-vue';

import { ENABLE_STATUS_OPTIONS, getOrgDetailApi } from '#/api';
import { formatDateTime } from '#/utils/time';

/** 需要展示详情的部门 ID，undefined 时抽屉内容为空 */
const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | OrgDTO>(null);
const loading = ref(false);

/** 部门状态 → 文本（org 无 web-options，用 EnableEnum 内置字典） */
function statusText(status?: EnableStatus) {
  return (
    ENABLE_STATUS_OPTIONS.find((item) => item.code === status)?.name ?? status ?? '-'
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
      // needParent/needLeader=true：后端在 parent / leader 字段回填上级部门与部门主管
      detailData.value = await getOrgDetailApi({ id, needLeader: true, needParent: true });
    } catch {
      detailData.value = null;
      message.error('部门详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 部门信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">部门信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">部门名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">部门编码</div>
            <div class="mt-1 break-all text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">上级部门</div>
            <div class="mt-1 break-all text-sm">{{ detailData.parent?.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">部门主管</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.leader?.nickName || detailData.leader?.username || '-' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">排序优先级</div>
            <div class="mt-1 text-sm">{{ detailData.priority ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1">
              <template v-if="detailData.status">
                <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
                  {{ statusText(detailData.status) }}
                </Tag>
              </template>
              <template v-else>-</template>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">联系电话</div>
            <div class="mt-1 break-all text-sm">{{ detailData.mobile || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">邮箱</div>
            <div class="mt-1 break-all text-sm">{{ detailData.email || '-' }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">地址</div>
            <div class="mt-1 break-all text-sm">{{ detailData.address || '-' }}</div>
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
    </div>
  </Spin>
</template>
