<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { InnerToolInfo } from '#/api';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Alert,
  Button,
  Drawer,
  Table,
  TabPane,
  Tabs,
} from 'ant-design-vue';

import { getInnerToolPageApi } from '#/api';
import TableCard from '#/components/list-page/TableCard.vue';

import McpToolTool from '../mcp/tool/index.vue';
import RegisteredTool from './registered-upsert.vue';

/** 当前激活 Tab：inner=内置工具 / mcp=MCP 工具 / registered=注册工具 */
const activeTab = ref<'inner' | 'mcp' | 'registered'>('inner');

/* ----------------------------- 内置工具 ----------------------------- */
const innerPager = reactive({ current: 1, pageSize: 10 });
const innerLoading = ref(false);
const innerRecords = ref<InnerToolInfo[]>([]);
const innerTotal = ref(0);

/** 入参 Schema 短文本（超长截断，悬停看完整） */
function innerSchemaText(raw?: string) {
  if (!raw) {
    return '-';
  }
  const full = safeJson(raw);
  return full.length > 50 ? `${full.slice(0, 50)}…` : full;
}

/** 入参 Schema 完整文本（解析失败回退原串） */
function innerSchemaTitle(raw?: string) {
  return raw ? safeJson(raw) : '-';
}

function safeJson(raw: string) {
  try {
    return JSON.stringify(JSON.parse(raw), null, 2);
  } catch {
    return raw;
  }
}

const innerColumns: TableColumnsType<InnerToolInfo> = [
  {
    dataIndex: 'toolName',
    key: 'toolName',
    title: '工具名称',
    width: 200,
    ellipsis: true,
  },
  {
    dataIndex: 'description',
    key: 'description',
    title: '描述',
    width: 320,
    ellipsis: true,
  },
  {
    dataIndex: 'providerClass',
    key: 'providerClass',
    title: '提供方',
    width: 200,
    ellipsis: true,
  },
  {
    dataIndex: 'inputJsonSchema',
    key: 'inputJsonSchema',
    title: '入参 Schema',
    width: 360,
    ellipsis: true,
  },
  {
    key: 'action',
    title: '操作',
    width: 90,
    fixed: 'right',
  },
];

async function loadInner() {
  innerLoading.value = true;
  try {
    const data = await getInnerToolPageApi({
      page: innerPager.current,
      pageSize: innerPager.pageSize,
    });
    innerRecords.value = data.records ?? [];
    innerTotal.value = data.total ?? 0;
  } finally {
    innerLoading.value = false;
  }
}

function handleInnerChange(pagination: {
  current?: number;
  pageSize?: number;
}) {
  innerPager.current = pagination.current ?? 1;
  innerPager.pageSize = pagination.pageSize ?? 10;
  loadInner();
}

/* 内置工具详情（后端无 detail 接口，数据取自行记录，客户端展示） */
const innerDetail = ref<InnerToolInfo | null>(null);
const innerDetailVisible = ref(false);

function openInnerDetail(record: InnerToolInfo) {
  innerDetail.value = record;
  innerDetailVisible.value = true;
}

onMounted(() => {
  loadInner();
});
</script>

<template>
  <Page>
    <TableCard>
      <div class="mb-3 text-xs text-muted-foreground">
        查看 agent 运行时注册的内置工具与 MCP 工具
      </div>
      <Tabs v-model:active-key="activeTab">
        <!-- 内置工具 -->
        <TabPane key="inner" tab="内置工具">
          <Alert
            class="mb-3"
            message="内置工具为后端运行时已注册工具（内置 + 自定义 + 第三方扩展），随服务启动加载，不支持关键字检索。"
            show-icon
            type="info"
          />
          <Table
            :columns="innerColumns"
            :data-source="innerRecords"
            :loading="innerLoading"
            :pagination="{
              current: innerPager.current,
              pageSize: innerPager.pageSize,
              showSizeChanger: true,
              showTotal: (t: number) => `共 ${t} 条`,
              total: innerTotal,
            }"
            :row-key="(r: InnerToolInfo) => r.toolName ?? ''"
            :scroll="{ x: 1100 }"
            @change="handleInnerChange"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'inputJsonSchema'">
                <span
                  :title="
                    innerSchemaTitle((record as InnerToolInfo).inputJsonSchema)
                  "
                >
                  {{
                    innerSchemaText((record as InnerToolInfo).inputJsonSchema)
                  }}
                </span>
              </template>
              <template v-else-if="column.key === 'action'">
                <Button
                  size="small"
                  type="link"
                  @click="openInnerDetail(record as InnerToolInfo)"
                >
                  详情
                </Button>
              </template>
            </template>
          </Table>

          <!-- 内置工具详情 -->
          <Drawer
            v-model:open="innerDetailVisible"
            :title="innerDetail?.toolName || '工具详情'"
            width="520"
          >
            <div v-if="innerDetail">
              <!-- 基础信息 -->
              <section>
                <div class="mb-3 flex items-center gap-2">
                  <span
                    class="inline-block h-3.5 w-1 rounded-sm bg-primary"
                  ></span>
                  <span class="text-sm font-semibold">基础信息</span>
                </div>
                <div class="grid grid-cols-1 gap-x-6 gap-y-4">
                  <div>
                    <div class="text-xs text-muted-foreground">工具名称</div>
                    <div class="mt-1 break-all text-sm">
                      {{ innerDetail.toolName || '-' }}
                    </div>
                  </div>
                  <div>
                    <div class="text-xs text-muted-foreground">提供方</div>
                    <div class="mt-1 break-all text-sm">
                      {{ innerDetail.providerClass || '-' }}
                    </div>
                  </div>
                  <div>
                    <div class="text-xs text-muted-foreground">描述</div>
                    <div class="mt-1 break-all text-sm">
                      {{ innerDetail.description || '-' }}
                    </div>
                  </div>
                </div>
              </section>

              <div class="my-5 border-t border-dashed border-border"></div>

              <!-- 入参 Schema -->
              <section>
                <div class="mb-3 flex items-center gap-2">
                  <span
                    class="inline-block h-3.5 w-1 rounded-sm bg-primary"
                  ></span>
                  <span class="text-sm font-semibold">入参 Schema</span>
                </div>
                <pre
                  class="max-h-72 overflow-auto rounded-md bg-muted p-3 text-xs leading-relaxed"
                  >{{ innerSchemaTitle(innerDetail.inputJsonSchema) }}</pre>
              </section>
            </div>
          </Drawer>
        </TabPane>

        <!-- MCP 工具（复用 agent/mcp/tool 组件，展示跨 Server 的全部工具） -->
        <TabPane key="mcp" tab="MCP 工具">
          <McpToolTool v-if="activeTab === 'mcp'" embedded />
        </TabPane>

        <!-- 注册工具：用户自定义工具（目前仅 HTTP），支持注册/编辑/测试调用 -->
        <TabPane key="registered" tab="注册工具">
          <RegisteredTool v-if="activeTab === 'registered'" />
        </TabPane>
      </Tabs>
    </TableCard>
  </Page>
</template>
