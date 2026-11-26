<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  ContractDTO,
  ContractFileType,
  ContractNature,
  ContractPartyBType,
  ContractType,
  WebOption,
} from '#/api';

import { ref, watch } from 'vue';

import { message, Spin, Table, TabPane, Tabs, Tag } from 'ant-design-vue';

import {
  getContractDetailApi,
  getContractFileTypeOptions,
  getContractNatureOptions,
  getContractPartyBTypeOptions,
  getContractTypeOptions,
} from '#/api';
import { formatDateTime } from '#/utils/time';

const props = defineProps<{
  id?: number;
}>();

const detailData = ref<ContractDTO | null>(null);
const loading = ref(false);

const typeOptions = ref<WebOption[]>([]);
const contractTypeOptions = ref<WebOption[]>([]);
const natureOptions = ref<WebOption[]>([]);
const fileTypeOptions = ref<WebOption[]>([]);

function optionText(options: WebOption[], code?: string) {
  if (!code) return '-';
  return options.find((item) => item.code === code)?.name ?? code;
}

function partyBTypeText(type?: ContractPartyBType) {
  return optionText(typeOptions.value, type);
}

function contractTypeText(type?: ContractType) {
  return optionText(contractTypeOptions.value, type);
}

function contractNatureText(nature?: ContractNature) {
  return optionText(natureOptions.value, nature);
}

function fileTypeText(fileType?: ContractFileType) {
  return optionText(fileTypeOptions.value, fileType);
}

function logActionText(action?: string) {
  if (action === 'CREATE') return '创建';
  if (action === 'UPDATE') return '修改';
  return action || '-';
}

const attachmentColumns: TableColumnsType = [
  { dataIndex: 'name', key: 'name', title: '附件名称', minWidth: 160 },
  { dataIndex: 'fileType', key: 'fileType', title: '格式', width: 90 },
  { dataIndex: 'url', key: 'url', title: '访问地址', minWidth: 240 },
  { dataIndex: 'priority', key: 'priority', title: '排序', width: 70 },
];

const logColumns: TableColumnsType = [
  { dataIndex: 'action', key: 'action', title: '类型', width: 90 },
  { dataIndex: 'summary', key: 'summary', title: '变更摘要', minWidth: 220 },
  { dataIndex: 'creator', key: 'creator', title: '操作人', width: 110 },
  { dataIndex: 'createTime', key: 'createTime', title: '操作时间', width: 170 },
];

watch(
  () => props.id,
  async (id) => {
    if (id === undefined || !Number.isInteger(id) || id <= 0) {
      detailData.value = null;
      return;
    }
    loading.value = true;
    try {
      detailData.value = await getContractDetailApi(id, {
        needAttachments: true,
        needLogs: true,
      });
    } catch {
      detailData.value = null;
      message.error('合同详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

getContractPartyBTypeOptions().then((options) => {
  typeOptions.value = options;
});
getContractTypeOptions().then((options) => {
  contractTypeOptions.value = options;
});
getContractNatureOptions().then((options) => {
  natureOptions.value = options;
});
getContractFileTypeOptions().then((options) => {
  fileTypeOptions.value = options;
});
</script>

<template>
  <Spin :spinning="loading">
    <template v-if="detailData">
      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">合同信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">合同编码</div>
            <div class="text-sm">{{ detailData.code || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">合同名称</div>
            <div class="text-sm">{{ detailData.name || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">合同类型</div>
            <div class="text-sm">{{ contractTypeText(detailData.contractType) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">合同性质</div>
            <div class="text-sm">{{ contractNatureText(detailData.contractNature) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">原始 PDF</div>
            <div class="text-sm">
              <a
                v-if="detailData.originPdfUrl"
                :href="detailData.originPdfUrl"
                class="break-all text-xs"
                target="_blank"
              >
                {{ detailData.originPdfUrl }}
              </a>
              <span v-else>-</span>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">甲方</div>
            <div class="text-sm break-all">
              {{ detailData.partyAName || '-' }}
              <span v-if="detailData.partyACode" class="text-xs text-muted-foreground">
                （{{ detailData.partyACode }}）
              </span>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">乙方</div>
            <div class="text-sm break-all">
              {{ detailData.partyBName || '-' }}
              <Tag v-if="detailData.partyBType" class="ml-1" color="blue">
                {{ partyBTypeText(detailData.partyBType) }}
              </Tag>
            </div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">乙方编码</div>
            <div class="text-sm">{{ detailData.partyBCode || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">合同金额</div>
            <div class="text-sm">{{ detailData.amount ?? '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">签订日期</div>
            <div class="text-sm">{{ detailData.signDate || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">生效日期</div>
            <div class="text-sm">{{ detailData.startDate || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">到期日期</div>
            <div class="text-sm">{{ detailData.endDate || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">状态</div>
            <div class="text-sm">
              <Tag :color="detailData.status === 'ENABLE' ? 'success' : 'error'">
                {{ detailData.status === 'ENABLE' ? '启用' : '禁用' }}
              </Tag>
            </div>
          </div>
          <div class="col-span-2">
            <div class="text-xs text-muted-foreground">备注</div>
            <div class="text-sm break-all">{{ detailData.remark || '-' }}</div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <section>
        <div class="mb-3 flex items-center gap-2">
          <span class="inline-block h-3.5 w-1 rounded-sm bg-primary"></span>
          <span class="text-sm font-semibold">系统信息</span>
        </div>
        <div class="grid grid-cols-2 gap-x-6 gap-y-4">
          <div>
            <div class="text-xs text-muted-foreground">创建人</div>
            <div class="text-sm">{{ detailData.creator || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">创建时间</div>
            <div class="text-sm">{{ formatDateTime(detailData.createTime) }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改人</div>
            <div class="text-sm">{{ detailData.modifier || '-' }}</div>
          </div>
          <div>
            <div class="text-xs text-muted-foreground">修改时间</div>
            <div class="text-sm">{{ formatDateTime(detailData.modifyTime) }}</div>
          </div>
        </div>
      </section>

      <div class="my-5 border-t border-dashed border-border"></div>

      <Tabs size="small">
        <TabPane key="attachment" tab="附件">
          <Table
            :columns="attachmentColumns"
            :data-source="detailData.attachments ?? []"
            :pagination="false"
            row-key="id"
            size="small"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'fileType'">
                {{ fileTypeText(record.fileType as ContractFileType) }}
              </template>
              <template v-if="column.key === 'url'">
                <a :href="record.url" class="break-all text-xs" target="_blank">{{ record.url }}</a>
              </template>
            </template>
            <template #emptyText>
              <span class="text-xs text-muted-foreground">暂未维护附件</span>
            </template>
          </Table>
        </TabPane>
        <TabPane key="log" tab="变更日志">
          <Table
            :columns="logColumns"
            :data-source="detailData.logs ?? []"
            :pagination="false"
            row-key="id"
            size="small"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'action'">
                <Tag :color="record.action === 'CREATE' ? 'success' : 'blue'">
                  {{ logActionText(record.action) }}
                </Tag>
              </template>
              <template v-if="column.key === 'createTime'">
                {{ formatDateTime(record.createTime) }}
              </template>
            </template>
            <template #emptyText>
              <span class="text-xs text-muted-foreground">暂无变更日志</span>
            </template>
          </Table>
        </TabPane>
      </Tabs>
    </template>
    <div v-else class="py-10 text-center text-sm text-muted-foreground">暂无合同详情</div>
  </Spin>
</template>
