<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  KnowledgeCollectionDTO,
  KnowledgeDTO,
  KnowledgeRecallTestParams,
  KnowledgeRecallTestResp,
} from '#/api';

import { onMounted, reactive, ref, watch } from 'vue';

import {
  Alert,
  Button,
  Card,
  Form,
  Input,
  InputNumber,
  Modal,
  Select,
  Space,
  Switch,
  Table,
  Tag,
} from 'ant-design-vue';

import {
  getKnowledgeCollectionListApi,
  getKnowledgeListApi,
  recallTestKnowledgeApi,
} from '#/api';

const props = defineProps<{ knowledgeId?: number }>();

/** 知识库下拉 */
const knowledgeOptions = ref<{ id: number; name: string }[]>([]);
/** Collection 下拉（随所选知识库加载） */
const collectionOptions = ref<{ id: number; name: string }[]>([]);

const form = reactive<{
  knowledgeId?: number;
  collectionId?: number;
  query?: string;
  topK?: number;
  similarityThreshold?: number;
  onlyEnabledDocuments?: boolean;
}>({
  knowledgeId: props.knowledgeId,
  collectionId: undefined,
  query: '',
  topK: 5,
  similarityThreshold: undefined,
  onlyEnabledDocuments: false,
});

const testing = ref(false);
const result = ref<KnowledgeRecallTestResp>();
/** 全文弹窗 */
const fullTextVisible = ref(false);
const fullText = ref('');
/** 页面内状态提示（校验/加载/成功/失败/空结果），避免仅依赖 toast 被忽略 */
const notice = ref<{ type: 'success' | 'info' | 'warning' | 'error'; text: string } | null>(null);

function openFullText(text?: string) {
  fullText.value = text ?? '';
  fullTextVisible.value = true;
}

async function loadKnowledgeOptions() {
  try {
    const list = await getKnowledgeListApi();
    knowledgeOptions.value = list
      .filter((item: KnowledgeDTO) => item.id != null)
      .map((item: KnowledgeDTO) => ({ id: item.id!, name: item.name ?? '' }));
  } catch {
    knowledgeOptions.value = [];
  }
}

/** 知识库变化 → 重新加载其下的 Collection 选项 */
async function loadCollectionOptions(knowledgeId?: number) {
  collectionOptions.value = [];
  form.collectionId = undefined;
  if (!knowledgeId) {
    return;
  }
  try {
    const list = await getKnowledgeCollectionListApi({ knowledgeId });
    collectionOptions.value = (list ?? [])
      .filter((item: KnowledgeCollectionDTO) => item.id != null)
      .map((item: KnowledgeCollectionDTO) => ({
        id: item.id!,
        name: item.name ?? '',
      }));
  } catch {
    collectionOptions.value = [];
  }
}

watch(
  () => form.knowledgeId,
  (id) => {
    void loadCollectionOptions(id);
  },
);

async function handleRecall() {
  notice.value = null;
  result.value = undefined;
  if (!form.knowledgeId) {
    notice.value = { type: 'warning', text: '请先选择知识库' };
    return;
  }
  if (!form.query?.trim()) {
    notice.value = { type: 'warning', text: '请输入检索文本' };
    return;
  }
  testing.value = true;
  notice.value = { type: 'info', text: '召回检索中…' };
  try {
    const params: KnowledgeRecallTestParams = {
      knowledgeId: form.knowledgeId,
      query: form.query.trim(),
      onlyEnabledDocuments: form.onlyEnabledDocuments,
    };
    if (form.collectionId) {
      params.collectionId = form.collectionId;
    }
    if (form.topK != null) {
      params.topK = form.topK;
    }
    if (form.similarityThreshold != null) {
      params.similarityThreshold = form.similarityThreshold;
    }
    const resp = await recallTestKnowledgeApi(params);
    result.value = resp;
    const totalHits =
      resp?.results?.reduce((sum, r) => sum + (r.hitCount ?? 0), 0) ?? 0;
    if (!resp?.results?.length) {
      notice.value = {
        type: 'info',
        text: '未召回任何结果（该知识库下无启用集合，或检索无命中）',
      };
    } else if (totalHits === 0) {
      notice.value = { type: 'info', text: '召回完成，但各集合均未命中切片' };
    } else {
      notice.value = { type: 'success', text: `召回完成，共命中 ${totalHits} 条切片` };
    }
  } catch (e) {
    const err = e as { message?: string; response?: { data?: { msg?: string } } };
    const msg = err?.response?.data?.msg ?? err?.message ?? '未知错误';
    notice.value = { type: 'error', text: `召回测试失败：${msg}` };
  } finally {
    testing.value = false;
  }
}

function resetForm() {
  notice.value = null;
  result.value = undefined;
  form.knowledgeId = props.knowledgeId;
  form.collectionId = undefined;
  form.query = '';
  form.topK = 5;
  form.similarityThreshold = undefined;
  form.onlyEnabledDocuments = false;
  void loadCollectionOptions(props.knowledgeId);
}

const hitColumns: TableColumnsType = [
  { title: '切片 ID', dataIndex: 'id', key: 'id', width: 200, ellipsis: true },
  { title: '相似度', dataIndex: 'score', key: 'score', width: 100 },
  { title: '文本', dataIndex: 'text', key: 'text', width: 560 },
  { title: '元数据', dataIndex: 'metadata', key: 'metadata', width: 280 },
];

onMounted(() => {
  void loadKnowledgeOptions();
  if (form.knowledgeId) {
    void loadCollectionOptions(form.knowledgeId);
  }
});
</script>

<template>
  <Card title="知识库召回测试" class="mb-4">
      <Form :model="form" layout="vertical">
        <div class="grid grid-cols-1 gap-4 md:grid-cols-2">
          <Form.Item label="知识库" required>
            <Select
              v-model:value="form.knowledgeId"
              class="w-full"
              placeholder="请选择知识库"
              show-search
              :options="
                knowledgeOptions.map((item) => ({
                  label: item.name,
                  value: item.id,
                }))
              "
            />
          </Form.Item>
          <Form.Item label="限定集合（Collection）">
            <Select
              v-model:value="form.collectionId"
              class="w-full"
              placeholder="留空则检索全部启用集合"
              allow-clear
              show-search
              :disabled="!form.knowledgeId"
              :options="
                collectionOptions.map((item) => ({
                  label: item.name,
                  value: item.id,
                }))
              "
            />
          </Form.Item>
          <Form.Item label="召回数量 topK">
            <InputNumber
              v-model:value="form.topK"
              class="w-full"
              :min="1"
              placeholder="默认 5"
            />
          </Form.Item>
          <Form.Item label="相似度阈值（0~1）">
            <InputNumber
              v-model:value="form.similarityThreshold"
              class="w-full"
              :min="0"
              :max="1"
              :step="0.01"
              placeholder="留空表示不过滤"
            />
          </Form.Item>
          <Form.Item label="仅召回启用文档">
            <Switch v-model:checked="form.onlyEnabledDocuments" />
          </Form.Item>
        </div>
        <Form.Item label="检索文本" required>
          <Input.TextArea
            v-model:value="form.query"
            :rows="3"
            placeholder="输入用于向量检索的查询文本"
          />
        </Form.Item>
        <Form.Item>
          <Space>
            <Button type="primary" :loading="testing" @click="handleRecall">
              开始召回测试
            </Button>
            <Button @click="resetForm">重置</Button>
          </Space>
        </Form.Item>
      </Form>
    </Card>

    <Alert
      v-if="notice"
      :type="notice.type"
      :message="notice.text"
      show-icon
      class="mb-4"
    />

    <Card v-if="result" :title="`召回结果（topK=${result.topK ?? '-'}）`">
      <div
        v-for="(item, idx) in result.results"
        :key="idx"
        class="mb-4 border-b border-dashed border-border pb-4 last:mb-0 last:border-0 last:pb-0"
      >
        <div class="mb-2 flex flex-wrap items-center gap-2">
          <span class="text-sm font-semibold">
            {{ item.collectionName || '未知集合' }}
          </span>
          <Tag v-if="item.collectionDistance">{{ item.collectionDistance }}</Tag>
          <Tag color="blue">命中 {{ item.hitCount ?? 0 }}</Tag>
          <Tag v-if="item.error" color="red">召回失败</Tag>
        </div>

        <div v-if="item.error" class="mb-2 text-sm text-red-500">
          {{ item.error }}
        </div>

        <Table
          v-else-if="item.hits?.length"
          :columns="hitColumns"
          :data-source="item.hits"
          :pagination="false"
          :scroll="{ x: 1140 }"
          row-key="id"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'score'">
              {{ (record as { score?: number }).score == null ? '-' : Number((record as { score?: number }).score).toFixed(4) }}
            </template>
            <template v-else-if="column.key === 'text'">
              <div class="text-sm">
                <div class="line-clamp-3 whitespace-pre-wrap break-all">
                  {{ (record as { text?: string }).text || '-' }}
                </div>
                <Button
                  v-if="(record as { text?: string }).text"
                  type="link"
                  size="small"
                  class="!px-0 !h-auto"
                  @click="openFullText((record as { text?: string }).text)"
                >
                  查看全文
                </Button>
              </div>
            </template>
            <template v-else-if="column.key === 'metadata'">
              <pre class="max-w-full overflow-auto text-xs">{{
                JSON.stringify((record as { metadata?: unknown }).metadata ?? {}, null, 2)
              }}</pre>
            </template>
          </template>
        </Table>
        <div v-else class="text-sm text-muted-foreground">无命中切片</div>
      </div>
    </Card>

    <Modal
      v-model:open="fullTextVisible"
      title="召回文本全文"
      :footer="null"
      width="720"
      wrap-class-name="recall-full-text-modal"
    >
      <div class="max-h-[60vh] overflow-auto whitespace-pre-wrap break-all text-sm leading-relaxed">
        {{ fullText }}
      </div>
    </Modal>
</template>
