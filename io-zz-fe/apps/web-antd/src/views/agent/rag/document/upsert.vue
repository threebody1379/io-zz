<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  KnowledgeCollectionDTO,
  KnowledgeDocumentChunkConfig,
  KnowledgeDocumentChunkStrategy,
  KnowledgeDocumentDTO,
  KnowledgeDocumentParseConfig,
  KnowledgeDocumentParserType,
  KnowledgeDocumentUpsertParams,
  KnowledgeDTO,
  OssUploadResp,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import {
  Form,
  Input,
  InputNumber,
  message,
  Radio,
  Select,
  Spin,
  Switch,
} from 'ant-design-vue';

import {
  getKnowledgeCollectionListApi,
  getKnowledgeDocumentChunkStrategyOptions,
  getKnowledgeDocumentDetailApi,
  getKnowledgeDocumentParserTypeOptions,
  getKnowledgeListApi,
  upsertKnowledgeDocumentApi,
} from '#/api';
import BackendUploader from '#/components/uploader/BackendUploader.vue';

/** 默认片长（字符/Token） */
const DEFAULT_CHUNK_SIZE = 800;
/** 默认片间重叠 */
const DEFAULT_OVERLAP = 100;

const props = defineProps<{
  /** 编辑时 ID，新增不传 */
  id?: number;
  /** 所属知识库 ID（由父级带入时作为新增默认值） */
  knowledgeId?: number;
  /** 所属知识集合 ID（由父级带入时作为新增默认值） */
  knowledgeCollectionId?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/**
 * 文档内容来源
 * - FILE：上传文档文件，上传后的访问地址写入 fileUrl
 * - TEXT：直接输入原始内容，写入 rawContent
 */
type ContentMode = 'FILE' | 'TEXT';

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);
/** 内容来源方式（默认上传文件） */
const contentMode = ref<ContentMode>('FILE');

const editFormRef = ref();

const knowledgeOptions = ref<{ label: string; value: number }[]>([]);
const collectionOptions = ref<{ label: string; value: number }[]>([]);
/** 解析器类型字典（后端 web-options 未提供，前端内置） */
const parserTypeOptions = getKnowledgeDocumentParserTypeOptions();
/** 分片策略字典（后端 web-options 未提供，前端内置） */
const chunkStrategyOptions = getKnowledgeDocumentChunkStrategyOptions();

const editForm = reactive<{
  /** 分片片长（TOKEN 策略为 Token 数，其余为字符数） */
  chunkSize?: number;
  chunkStrategy?: KnowledgeDocumentChunkStrategy;
  /** Docling 连接超时（秒） */
  connectTimeoutSeconds?: number;
  /** Docling Bearer Token，可为空 */
  doclingApiKey?: string;
  /** Docling 远端服务地址 */
  doclingBaseUrl?: string;
  fileUrl?: string;
  id?: number;
  knowledgeCollectionId?: number;
  knowledgeId?: number;
  /** 是否开启 OCR */
  ocr?: boolean;
  /** 分片重叠（单位同 chunkSize） */
  overlap?: number;
  parserType?: KnowledgeDocumentParserType;
  rawContent?: string;
  /** Docling 读取超时（秒） */
  readTimeoutSeconds?: number;
  status?: EnableStatus;
  title?: string;
}>({
  title: '',
  knowledgeId: undefined,
  knowledgeCollectionId: undefined,
  fileUrl: '',
  rawContent: '',
  status: 'ENABLE',
  parserType: 'TIKA',
  chunkStrategy: 'RECURSIVE_CHARACTER',
  chunkSize: DEFAULT_CHUNK_SIZE,
  overlap: DEFAULT_OVERLAP,
  doclingBaseUrl: '',
  doclingApiKey: '',
  ocr: false,
  connectTimeoutSeconds: undefined,
  readTimeoutSeconds: undefined,
});

/** 是否使用 Docling 远端解析（决定解析参数表单的显示与必填） */
const isDocling = computed(() => editForm.parserType === 'DOCLING');

/** 片长/重叠的单位文案：TOKEN 策略按 Token 计，其余按字符计 */
const chunkUnit = computed(() => (editForm.chunkStrategy === 'TOKEN' ? 'Token' : '字符'));

const editRules = computed<Record<string, RuleObject | RuleObject[]>>(() => ({
  title: [{ required: true, message: '请输入文档标题', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
  parserType: [{ required: true, message: '请选择解析器类型', trigger: 'change' }],
  chunkStrategy: [{ required: true, message: '请选择分片策略', trigger: 'change' }],
  chunkSize: [
    { required: true, message: '请输入分片大小', trigger: 'change' },
    {
      validator: (_rule: RuleObject, value: number) =>
        Number.isInteger(value) && value > 0
          ? Promise.resolve()
          : Promise.reject('分片大小必须为大于 0 的整数'),
      trigger: 'change',
    },
  ],
  overlap: [
    { required: true, message: '请输入分片重叠', trigger: 'change' },
    {
      validator: (_rule: RuleObject, value: number) => {
        const chunkSize = editForm.chunkSize;
        if (!Number.isInteger(value) || value < 0) {
          return Promise.reject('分片重叠必须为不小于 0 的整数');
        }
        if (chunkSize !== undefined && value >= chunkSize) {
          return Promise.reject(`分片重叠必须小于分片大小（${chunkSize}）`);
        }
        return Promise.resolve();
      },
      trigger: 'change',
    },
  ],
  // Docling 远端解析必须给出服务地址，否则解析阶段直接失败
  ...(isDocling.value
    ? {
        doclingBaseUrl: [
          { required: true, message: '请输入 Docling 服务地址', trigger: 'blur' },
        ],
      }
    : {}),
}));

function resetForm() {
  editForm.id = undefined;
  editForm.title = '';
  editForm.knowledgeId = props.knowledgeId;
  editForm.knowledgeCollectionId = props.knowledgeCollectionId;
  editForm.fileUrl = '';
  editForm.rawContent = '';
  editForm.status = 'ENABLE';
  editForm.parserType = 'TIKA';
  editForm.chunkStrategy = 'RECURSIVE_CHARACTER';
  editForm.chunkSize = DEFAULT_CHUNK_SIZE;
  editForm.overlap = DEFAULT_OVERLAP;
  editForm.doclingBaseUrl = '';
  editForm.doclingApiKey = '';
  editForm.ocr = false;
  editForm.connectTimeoutSeconds = undefined;
  editForm.readTimeoutSeconds = undefined;
  contentMode.value = 'FILE';
}

/**
 * 上传成功回填文件地址（/oss/file/upload 返回）
 * @description 优先取可访问的预览地址，其次取原始访问地址；标题为空时不覆盖用户输入
 */
function handleUploadSuccess(resp: OssUploadResp) {
  const url = resp?.previewUrl?.trim() || resp?.url?.trim();
  if (!url) {
    message.warning('上传成功但未返回文件地址，请重试或手动填写');
    return;
  }
  editForm.fileUrl = url;
  message.success('文档已上传，文件地址已回填');
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    // 并发加载候选知识库 / 集合，失败不阻塞主流程
    getKnowledgeListApi()
      .then((list: KnowledgeDTO[]) => {
        knowledgeOptions.value = list.map((item) => ({
          label: item.name ?? `（${item.id}）`,
          value: item.id,
        }));
      })
      .catch(() => {
        knowledgeOptions.value = [];
      });
    // 带入知识库时只展示其下的集合，否则展示全部
    getKnowledgeCollectionListApi(
      props.knowledgeId === undefined ? undefined : { knowledgeId: props.knowledgeId },
    )
      .then((list: KnowledgeCollectionDTO[]) => {
        collectionOptions.value = list.map((item) => ({
          label: item.name ?? `（${item.id}）`,
          value: item.id,
        }));
      })
      .catch(() => {
        collectionOptions.value = [];
      });
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail: KnowledgeDocumentDTO = await getKnowledgeDocumentDetailApi(id as number);
      editForm.id = detail.id;
      editForm.title = detail.title ?? '';
      editForm.knowledgeId = detail.knowledgeId;
      editForm.knowledgeCollectionId = detail.knowledgeCollectionId;
      editForm.fileUrl = detail.fileUrl ?? '';
      editForm.rawContent = detail.rawContent ?? '';
      editForm.status = detail.status ?? 'ENABLE';
      // 解析/分片配置：历史文档可能未配置，回落到默认值，避免保存后处理失败
      editForm.parserType = detail.parserType ?? 'TIKA';
      editForm.chunkStrategy = detail.chunkStrategy ?? 'RECURSIVE_CHARACTER';
      editForm.chunkSize = detail.chunkConfig?.chunkSize ?? DEFAULT_CHUNK_SIZE;
      editForm.overlap = detail.chunkConfig?.overlap ?? DEFAULT_OVERLAP;
      editForm.doclingBaseUrl = detail.parseConfig?.doclingBaseUrl ?? '';
      editForm.doclingApiKey = detail.parseConfig?.doclingApiKey ?? '';
      editForm.ocr = detail.parseConfig?.ocr ?? false;
      editForm.connectTimeoutSeconds = detail.parseConfig?.connectTimeoutSeconds;
      editForm.readTimeoutSeconds = detail.parseConfig?.readTimeoutSeconds;
      // 编辑时按已有内容回显来源方式：有文件地址走上传，否则走原始内容
      contentMode.value = detail.fileUrl ? 'FILE' : detail.rawContent ? 'TEXT' : 'FILE';
    } catch {
      message.error('文档详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/**
 * 提交新增/修改（由抽屉底栏按钮调用）
 * @returns 是否保存成功（校验失败或接口异常返回 false）
 */
async function submit(): Promise<boolean> {
  try {
    await editFormRef.value?.validate();
  } catch {
    return false;
  }
  // 按内容来源校验：上传模式须有文件地址，输入模式须有原始内容
  const fileUrl = (editForm.fileUrl ?? '').trim();
  const rawContent = (editForm.rawContent ?? '').trim();
  if (contentMode.value === 'FILE' && !fileUrl) {
    message.warning('请先上传文档文件');
    return false;
  }
  if (contentMode.value === 'TEXT' && !rawContent) {
    message.warning('请输入文档原始内容');
    return false;
  }
  saving.value = true;
  try {
    // 分片参数：片长与重叠必填，后端无默认兜底
    const chunkConfig: KnowledgeDocumentChunkConfig = {
      chunkSize: editForm.chunkSize,
      overlap: editForm.overlap,
    };
    // 解析参数：TIKA 本地解析无外部依赖，不传；DOCLING 必带远端地址，其余按需携带
    const parseConfig: KnowledgeDocumentParseConfig | undefined = isDocling.value
      ? {
          doclingBaseUrl: (editForm.doclingBaseUrl ?? '').trim(),
          ...(editForm.doclingApiKey?.trim()
            ? { doclingApiKey: editForm.doclingApiKey.trim() }
            : {}),
          ...(editForm.ocr === undefined ? {} : { ocr: editForm.ocr }),
          ...(editForm.connectTimeoutSeconds === undefined
            ? {}
            : { connectTimeoutSeconds: editForm.connectTimeoutSeconds }),
          ...(editForm.readTimeoutSeconds === undefined
            ? {}
            : { readTimeoutSeconds: editForm.readTimeoutSeconds }),
        }
      : undefined;
    const params: KnowledgeDocumentUpsertParams = {
      title: (editForm.title ?? '').trim(),
      status: (editForm.status ?? 'ENABLE') as EnableStatus,
      parserType: editForm.parserType,
      chunkStrategy: editForm.chunkStrategy,
      chunkConfig,
      ...(parseConfig ? { parseConfig } : {}),
      ...(editForm.knowledgeId !== undefined ? { knowledgeId: editForm.knowledgeId } : {}),
      ...(editForm.knowledgeCollectionId !== undefined
        ? { knowledgeCollectionId: editForm.knowledgeCollectionId }
        : {}),
      // 上传模式提交文件地址，输入模式提交原始内容（两者互斥，避免脏数据）
      ...(contentMode.value === 'FILE' ? { fileUrl } : { rawContent }),
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    await upsertKnowledgeDocumentApi(params);
    message.success(isEdit.value ? '修改成功' : '上传成功');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

/** 暴露给抽屉底栏：保存中状态 + 提交方法 */
defineExpose({ saving, submit });
</script>

<template>
  <Spin :spinning="loading">
    <Form
      ref="editFormRef"
      :label-col="{ span: 5 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 19 }"
    >
      <Form.Item label="文档标题" name="title">
        <Input v-model:value="editForm.title" placeholder="如 产品白皮书" />
      </Form.Item>
      <Form.Item label="所属知识库" name="knowledgeId">
        <Select
          v-model:value="editForm.knowledgeId"
          allow-clear
          placeholder="请选择知识库"
          :loading="!knowledgeOptions.length && loading"
          :options="knowledgeOptions"
        />
      </Form.Item>
      <Form.Item label="所属集合" name="knowledgeCollectionId">
        <Select
          v-model:value="editForm.knowledgeCollectionId"
          allow-clear
          placeholder="请选择集合"
          :loading="!collectionOptions.length && loading"
          :options="collectionOptions"
        />
      </Form.Item>
      <Form.Item label="内容来源">
        <Radio.Group v-model:value="contentMode">
          <Radio.Button value="FILE">上传文档</Radio.Button>
          <Radio.Button value="TEXT">输入内容</Radio.Button>
        </Radio.Group>
      </Form.Item>
      <template v-if="contentMode === 'FILE'">
        <Form.Item label="文档文件" required>
          <!-- 上传后由后端返回访问地址并回填到「文件地址」，未指定 OSS 桶时由后端默认处理 -->
          <BackendUploader
            allow-no-bucket
            biz-type="rag-document"
            :need-preview-url="true"
            @success="handleUploadSuccess"
          />
        </Form.Item>
        <Form.Item label="文件地址" name="fileUrl" required>
          <Input v-model:value="editForm.fileUrl" allow-clear placeholder="上传后自动回填，可手动修正" />
        </Form.Item>
      </template>
      <Form.Item v-else label="原始内容" name="rawContent" required>
        <Input.TextArea
          v-model:value="editForm.rawContent"
          :auto-size="{ minRows: 6, maxRows: 12 }"
          placeholder="直接输入文档原始文本内容"
        />
      </Form.Item>
      <!-- 解析与分片配置：后端无默认兜底，缺失会导致文档处理失败，故均必填 -->
      <Form.Item label="解析器类型" name="parserType">
        <Select
          v-model:value="editForm.parserType"
          placeholder="请选择解析器类型"
          :options="parserTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <template v-if="isDocling">
        <Form.Item label="Docling 地址" name="doclingBaseUrl" required>
          <Input
            v-model:value="editForm.doclingBaseUrl"
            allow-clear
            placeholder="如 http://127.0.0.1:5001"
          />
        </Form.Item>
        <Form.Item label="Docling Token" name="doclingApiKey">
          <Input
            v-model:value="editForm.doclingApiKey"
            allow-clear
            placeholder="Bearer Token，可为空"
          />
        </Form.Item>
        <Form.Item label="连接超时" name="connectTimeoutSeconds">
          <InputNumber
            v-model:value="editForm.connectTimeoutSeconds"
            :min="1"
            :precision="0"
            addon-after="秒"
            class="w-full"
            placeholder="可为空"
          />
        </Form.Item>
        <Form.Item label="读取超时" name="readTimeoutSeconds">
          <InputNumber
            v-model:value="editForm.readTimeoutSeconds"
            :min="1"
            :precision="0"
            addon-after="秒"
            class="w-full"
            placeholder="版面解析较慢，可为空"
          />
        </Form.Item>
        <Form.Item label="开启 OCR" name="ocr">
          <Switch v-model:checked="editForm.ocr" />
        </Form.Item>
      </template>
      <Form.Item label="分片策略" name="chunkStrategy">
        <Select
          v-model:value="editForm.chunkStrategy"
          placeholder="请选择分片策略"
          :options="chunkStrategyOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item :label="`分片大小（${chunkUnit}）`" name="chunkSize">
        <InputNumber
          v-model:value="editForm.chunkSize"
          :min="1"
          :precision="0"
          class="w-full"
          placeholder="单片目标大小"
        />
      </Form.Item>
      <Form.Item :label="`分片重叠（${chunkUnit}）`" name="overlap">
        <InputNumber
          v-model:value="editForm.overlap"
          :max="(editForm.chunkSize ?? 1) - 1"
          :min="0"
          :precision="0"
          class="w-full"
          placeholder="须小于分片大小"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          placeholder="请选择状态"
          :options="[
            { label: '启用', value: 'ENABLE' },
            { label: '禁用', value: 'DISABLE' },
          ]"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
