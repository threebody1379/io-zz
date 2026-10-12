<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  EnableStatus,
  KnowledgeCollectionDistance,
  KnowledgeCollectionDTO,
  KnowledgeCollectionUpsertParams,
  KnowledgeDTO,
  WebOption,
} from '#/api';

import { computed, reactive, ref, watch } from 'vue';

import { Form, Input, InputNumber, message, Radio, Select, Spin } from 'ant-design-vue';

import {
  getKnowledgeCollectionDetailApi,
  getKnowledgeCollectionDistanceOptions,
  getKnowledgeDataSourceCollectionDetailApi,
  getKnowledgeDataSourceCollectionsApi,
  getKnowledgeDataSourceListApi,
  getKnowledgeListApi,
  upsertKnowledgeCollectionApi,
} from '#/api';

const props = defineProps<{
  /** 编辑时 ID，新增不传 */
  id?: number;
  /** 预置所属知识库 ID（抽屉内新增数据集时由父级传入并锁定） */
  knowledgeId?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 向量库 collection 命名规则：字母/数字/下划线/连字符，长度 1-255 */
const COLLECTION_NAME_PATTERN = /^[A-Za-z0-9_-]{1,255}$/;

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();

const knowledgeOptions = ref<{ label: string; value: number }[]>([]);
const knowledgeList = ref<KnowledgeDTO[]>([]);
/** 向量数据源 ID → 数据源 code */
const dataSourceCodeMap = ref<Map<number, string>>(new Map());
/** 所选知识库对应数据源中已存在的集合名称 */
const existingCollections = ref<string[]>([]);
const existingCollectionsLoading = ref(false);
const distanceOptions = ref<WebOption[]>([]);

/** 新增时的创建方式：CREATE 在向量库中新建 / REUSE 复用已有集合 */
const createMode = ref<'CREATE' | 'REUSE'>('CREATE');

const editForm = reactive<{
  description?: string;
  distance?: KnowledgeCollectionDistance;
  embeddingDim?: number;
  id?: number;
  knowledgeId?: number;
  name?: string;
  status?: EnableStatus;
  tags?: string[];
}>({
  name: '',
  knowledgeId: undefined,
  distance: undefined,
  embeddingDim: undefined,
  description: '',
  status: 'ENABLE',
  tags: [],
});

/** 新增且选择「在向量库中新建」：distance / embeddingDim 必填 */
const isInitCollection = computed(() => !isEdit.value && createMode.value === 'CREATE');

/** 向量配置（距离度量 / 向量维度）：复用已有集合时由向量库回填，无需填写 */
const showVectorConfig = computed(() => isEdit.value || isInitCollection.value);

/** 复用已有集合且已选中集合名称：展示由向量库回填的向量维度 / 距离度量（只读） */
const isReuseSelected = computed(
  () => !isEdit.value && createMode.value === 'REUSE' && !!editForm.name,
);

const editRules = computed<Record<string, RuleObject[]>>(() => ({
  name: [
    { required: true, message: '请输入集合名称', trigger: 'blur' },
    {
      message: '仅允许字母、数字、下划线、连字符，长度 1-255',
      pattern: COLLECTION_NAME_PATTERN,
      trigger: 'blur',
    },
  ],
  knowledgeId: isEdit.value
    ? []
    : [{ required: true, message: '请选择所属知识库', trigger: 'change' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
  distance: isInitCollection.value
    ? [{ required: true, message: '请选择距离度量方式', trigger: 'change' }]
    : [],
  embeddingDim: isInitCollection.value
    ? [{ required: true, message: '请输入向量维度', trigger: 'blur' }]
    : [],
}));

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  createMode.value = 'CREATE';
  editForm.knowledgeId = undefined;
  editForm.distance = undefined;
  editForm.embeddingDim = undefined;
  editForm.description = '';
  editForm.status = 'ENABLE';
  editForm.tags = [];
  existingCollections.value = [];
}

/** 按所选知识库关联的向量数据源，拉取其中已存在的集合名称（复用场景） */
async function loadExistingCollections() {
  const knowledge = knowledgeList.value.find((item) => item.id === editForm.knowledgeId);
  const dataSourceId = knowledge?.knowledgeDataSourceId;
  const code = dataSourceId === undefined ? undefined : dataSourceCodeMap.value.get(dataSourceId);
  if (!code) {
    existingCollections.value = [];
    return;
  }
  existingCollectionsLoading.value = true;
  try {
    existingCollections.value = (await getKnowledgeDataSourceCollectionsApi({ code })) ?? [];
  } catch {
    existingCollections.value = [];
  } finally {
    existingCollectionsLoading.value = false;
  }
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    getKnowledgeListApi()
      .then((list: KnowledgeDTO[]) => {
        knowledgeList.value = list;
        knowledgeOptions.value = list.map((item) => ({
          label: item.name ?? `（${item.id}）`,
          value: item.id,
        }));
      })
      .catch(() => {
        knowledgeList.value = [];
        knowledgeOptions.value = [];
      });
    getKnowledgeDataSourceListApi()
      .then((list) => {
        dataSourceCodeMap.value = new Map<number, string>(
          list.map((item) => [item.id, item.code ?? '']),
        );
      })
      .catch(() => {
        dataSourceCodeMap.value = new Map<number, string>();
      });
    getKnowledgeCollectionDistanceOptions()
      .then((options) => {
        distanceOptions.value = options;
      })
      .catch(() => {
        distanceOptions.value = [];
      });
    if (!isEdit.value) {
      // 抽屉内新增场景：预置并锁定所属知识库
      if (props.knowledgeId !== undefined) {
        editForm.knowledgeId = props.knowledgeId;
      }
      return;
    }
    loading.value = true;
    try {
      const detail: KnowledgeCollectionDTO = await getKnowledgeCollectionDetailApi(id as number);
      editForm.id = detail.id;
      editForm.name = detail.name ?? '';
      editForm.knowledgeId = detail.knowledgeId;
      editForm.distance = detail.distance;
      editForm.embeddingDim = detail.embeddingDim;
      editForm.description = detail.description ?? '';
      editForm.status = detail.status ?? 'ENABLE';
      editForm.tags = (detail.tags ?? []).map((item) => item);
    } catch {
      message.error('集合详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/** 切换知识库 / 创建方式时，同步「复用已有集合」相关状态（清空已选集合并重新拉取） */
function syncReuseState() {
  if (isEdit.value || isInitCollection.value) {
    existingCollections.value = [];
    return;
  }
  editForm.name = '';
  editForm.embeddingDim = undefined;
  editForm.distance = undefined;
  loadExistingCollections();
}

watch(() => [editForm.knowledgeId, createMode.value], syncReuseState);

/** 仅切换创建方式时：清空已选集合名称与回填的向量元信息（新建 / 复用互相切换都要清） */
watch(createMode, () => {
  if (isEdit.value) {
    return;
  }
  editForm.name = '';
  editForm.embeddingDim = undefined;
  editForm.distance = undefined;
});

/** 复用已有集合时，选择集合名称后按数据源 /collection/detail 回填向量维度与距离度量 */
watch(
  () => editForm.name,
  async (name) => {
    if (isEdit.value || createMode.value !== 'REUSE' || !name) {
      return;
    }
    const knowledge = knowledgeList.value.find((item) => item.id === editForm.knowledgeId);
    const dataSourceId = knowledge?.knowledgeDataSourceId;
    const code =
      dataSourceId === undefined ? undefined : dataSourceCodeMap.value.get(dataSourceId);
    if (!code) {
      editForm.embeddingDim = undefined;
      editForm.distance = undefined;
      return;
    }
    try {
      const detail = await getKnowledgeDataSourceCollectionDetailApi({ code, collectionName: name });
      editForm.embeddingDim = detail.embeddingDim;
      editForm.distance = detail.distance;
    } catch {
      editForm.embeddingDim = undefined;
      editForm.distance = undefined;
    }
  },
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
  saving.value = true;
  try {
    const params: KnowledgeCollectionUpsertParams = {
      name: (editForm.name ?? '').trim(),
      status: (editForm.status ?? 'ENABLE') as EnableStatus,
      ...(editForm.knowledgeId !== undefined ? { knowledgeId: editForm.knowledgeId } : {}),
      ...(editForm.embeddingDim !== undefined && showVectorConfig.value
        ? { embeddingDim: editForm.embeddingDim }
        : {}),
      ...(editForm.distance !== undefined && showVectorConfig.value
        ? { distance: editForm.distance }
        : {}),
      ...((editForm.description ?? '').trim()
        ? { description: (editForm.description ?? '').trim() }
        : {}),
      ...(editForm.tags?.length ? { tags: editForm.tags } : {}),
      ...(isEdit.value && editForm.id ? { id: editForm.id } : {}),
    };
    if (!isEdit.value) {
      params.initCollection = createMode.value === 'CREATE';
    }
    await upsertKnowledgeCollectionApi(params);
    message.success(isEdit.value ? '修改成功' : '新增成功');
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
      <Form.Item v-if="!isEdit" label="创建方式">
        <Radio.Group v-model:value="createMode">
          <Radio value="CREATE">在向量数据源中新建</Radio>
          <Radio value="REUSE">复用已有集合</Radio>
        </Radio.Group>
      </Form.Item>
      <Form.Item label="所属知识库" name="knowledgeId">
        <Select
          v-model:value="editForm.knowledgeId"
          allow-clear
          placeholder="请选择知识库"
          :disabled="isEdit || props.knowledgeId !== undefined"
          :loading="!knowledgeOptions.length && loading"
          :options="knowledgeOptions"
        />
      </Form.Item>
      <Form.Item
        :extra="
          isInitCollection
            ? '即向量库中真实 collection 名称，仅支持字母、数字、下划线、连字符'
            : '复用已存在集合，距离度量与向量维度由向量库元信息回填'
        "
        label="集合名称"
        name="name"
      >
        <Input
          v-if="isEdit || isInitCollection"
          v-model:value="editForm.name"
          placeholder="如 product_faq"
          :disabled="isEdit"
        />
        <Select
          v-else
          v-model:value="editForm.name"
          allow-clear
          placeholder="请选择向量库中已存在的集合"
          show-search
          :loading="existingCollectionsLoading"
          :options="existingCollections.map((item) => ({ label: item, value: item }))"
        />
      </Form.Item>
      <Form.Item v-if="showVectorConfig || isReuseSelected" label="向量维度" name="embeddingDim">
        <InputNumber
          v-model:value="editForm.embeddingDim"
          :disabled="isEdit || createMode === 'REUSE'"
          :min="1"
          class="w-full"
          placeholder="如 1024"
        />
      </Form.Item>
      <Form.Item v-if="showVectorConfig || isReuseSelected" label="距离度量" name="distance">
        <Select
          v-model:value="editForm.distance"
          allow-clear
          placeholder="请选择距离度量方式"
          :disabled="isEdit || createMode === 'REUSE'"
          :options="distanceOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item label="标签" name="tags">
        <Select v-model:value="editForm.tags" allow-clear mode="tags" placeholder="输入后回车添加标签" />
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
      <Form.Item label="描述" name="description">
        <Input.TextArea
          v-model:value="editForm.description"
          :auto-size="{ minRows: 3, maxRows: 6 }"
          placeholder="集合的用途、范围说明"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
