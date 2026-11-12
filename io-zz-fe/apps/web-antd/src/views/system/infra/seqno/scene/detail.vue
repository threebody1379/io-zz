<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  SeqnoLogDTO,
  SeqnoResetType,
  SeqnoSceneDTO,
  SeqnoStatus,
  WebOption,
} from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Table, Tag } from 'ant-design-vue';

import {
  getSeqnoResetTypeOptions,
  getSeqnoSceneDetailApi,
  getSeqnoStatusOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<null | SeqnoSceneDTO>(null);
const loading = ref(false);
const statusOptions = ref<WebOption[]>([]);
const resetTypeOptions = ref<WebOption[]>([]);

const logColumns: TableColumnsType = [
  { dataIndex: 'generatedCode', key: 'generatedCode', title: '编码', ellipsis: true },
  { dataIndex: 'seqValue', key: 'seqValue', title: '流水值', width: 100 },
  { dataIndex: 'bizDate', key: 'bizDate', title: '周期键', width: 120 },
  { dataIndex: 'creator', key: 'creator', title: '取号人', width: 100 },
  { dataIndex: 'createTime', key: 'createTime', title: '取号时间', width: 170 },
];

function optionText(options: WebOption[], code?: string) {
  return options.find((item) => item.code === code)?.name ?? code ?? '-';
}

function statusColor(status?: SeqnoStatus) {
  return status === 'ENABLE' ? 'success' : 'default';
}

function ruleText(data: SeqnoSceneDTO) {
  if (data.pattern) {
    return data.pattern;
  }
  const parts = [data.prefix, data.datePattern].filter(Boolean);
  return `${parts.join('') || '(无前缀)'}[${data.seqLength ?? 5}位流水]`;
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
      // 后端 detail 复用 ListReq，可一并带回示例编码与最近流水
      detailData.value = await getSeqnoSceneDetailApi({
        id,
        needLogs: true,
        needSample: true,
      });
    } catch {
      detailData.value = null;
      message.error('场景详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getSeqnoStatusOptions().then((options) => {
  statusOptions.value = options;
});
getSeqnoResetTypeOptions().then((options) => {
  resetTypeOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <div v-if="detailData">
      <!-- 基础信息 -->
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">基础信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">场景名称</div>
            <div class="mt-1 break-all text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">场景编码</div>
            <div class="mt-1 break-all text-sm font-mono">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">归属服务</div>
            <div class="mt-1 flex flex-wrap gap-1">
              <Tag v-for="item in detailData.owner ?? []" :key="item" color="blue">
                {{ item }}
              </Tag>
              <span v-if="!detailData.owner?.length" class="text-sm">-</span>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="mt-1 text-sm">
              <Tag :color="statusColor(detailData.status)">
                {{ optionText(statusOptions, detailData.status as SeqnoStatus) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">备注</div>
            <div class="mt-1 break-all text-sm">{{ detailData.remark || '-' }}</div>
          </div>
        </div>
      </section>

      <!-- 编码规则 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">编码规则</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">
              {{ detailData.pattern ? '编码模板' : '兼容模式（前缀 + 日期 + 流水）' }}
            </div>
            <div class="mt-1 break-all text-sm font-mono">{{ ruleText(detailData) }}</div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">示例编码（基于当前流水预览）</div>
            <div class="mt-1 break-all text-sm font-mono text-primary">
              {{ detailData.sample || '需提供模板参数或暂无预览' }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">流水位数 / 起始值 / 步长</div>
            <div class="mt-1 text-sm">
              {{ detailData.seqLength ?? 5 }} / {{ detailData.seqStart ?? 1 }} /
              {{ detailData.step ?? 1 }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">前缀 / 日期格式</div>
            <div class="mt-1 break-all text-sm">
              {{ detailData.prefix || '-' }} / {{ detailData.datePattern || '-' }}
            </div>
          </div>
        </div>
      </section>

      <!-- 运行状态 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">运行状态</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">当前流水（下一次发号取值）</div>
            <div class="mt-1 text-sm font-mono">{{ detailData.currentValue ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">重置周期</div>
            <div class="mt-1 text-sm">
              {{ optionText(resetTypeOptions, detailData.resetType as SeqnoResetType) }}
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">最近发号周期键</div>
            <div class="mt-1 text-sm font-mono">{{ detailData.lastIssueDate || '-' }}</div>
          </div>
        </div>
      </section>

      <!-- 最近流水 -->
      <div class="my-5 border-t border-dashed border-border"></div>
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">最近流水</span>
          <span class="text-xs text-muted-foreground">（最多 500 条）</span>
        </div>
        <Table
          :columns="logColumns"
          :data-source="detailData.logs ?? []"
          :pagination="false"
          :scroll="{ y: 260 }"
          row-key="id"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'generatedCode'">
              <span class="font-mono">{{ (record as SeqnoLogDTO).generatedCode || '-' }}</span>
            </template>
            <template v-if="column.key === 'createTime'">
              {{ formatDateTime((record as SeqnoLogDTO).createTime) }}
            </template>
          </template>
        </Table>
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
            <div class="mt-1 text-sm">{{ formatDateTime(detailData.createTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="mt-1 break-all text-sm">{{ detailData.modifier || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="mt-1 text-sm">{{ formatDateTime(detailData.modifyTime) }}</div>
          </div>
        </div>
      </section>
    </div>
  </Spin>
</template>
