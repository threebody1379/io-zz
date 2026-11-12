<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  SeqnoResetType,
  SeqnoSceneUpsertParams,
  SeqnoStatus,
  WebOption,
} from '#/api';

import { computed, onMounted, reactive, ref, watch } from 'vue';

import {
  AutoComplete,
  Button,
  Form,
  Input,
  InputNumber,
  message,
  Select,
  Spin,
  Tag,
  Tooltip,
} from 'ant-design-vue';

import {
  getFoundationOwnerOptionsApi,
  getSeqnoResetTypeOptions,
  getSeqnoSceneDetailApi,
  getSeqnoSegmentTypeOptions,
  getSeqnoStatusOptions,
  upsertSeqnoSceneApi,
} from '#/api';

const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();

const trimText = (value?: string) => value?.trim() ?? '';

const editForm = reactive<{
  code: string;
  datePattern: string;
  id?: number;
  name: string;
  owner: string[];
  pattern: string;
  prefix: string;
  remark: string;
  resetType?: SeqnoResetType;
  seqLength?: number;
  seqStart?: number;
  status?: SeqnoStatus;
  step?: number;
}>({
  id: undefined,
  name: '',
  code: '',
  owner: [],
  pattern: '',
  prefix: '',
  datePattern: '',
  seqLength: 5,
  seqStart: 1,
  step: 1,
  resetType: 'NONE',
  status: 'ENABLE',
  remark: '',
});

const editRules: Record<string, RuleObject | RuleObject[]> = {
  name: [{ required: true, message: '请输入场景名称', trigger: 'blur' }],
  code: [{ required: true, message: '请输入场景编码', trigger: 'blur' }],
  status: [{ required: true, message: '请选择状态', trigger: 'change' }],
  pattern: [
    {
      // 兜底校验：历史畸形模板拆成块后若未删干净，仍与后端 CodePatternParser 规则一致
      validator: (_rule: RuleObject, value?: string) => {
        const template = trimText(value);
        if (!template) {
          return Promise.resolve();
        }
        const placeholder = /\$\{([^}]*)\}/g;
        const bodies: string[] = [];
        let cursor = 0;
        let match = placeholder.exec(template);
        while (match) {
          const plain = template.slice(cursor, match.index);
          if (plain.includes('${') || plain.includes('}')) {
            return Promise.reject(new Error('模板存在未闭合的 ${ 或多余的 }'));
          }
          const body = match[1]?.trim() ?? '';
          if (body.includes('${')) {
            return Promise.reject(new Error('编码段不允许嵌套 ${'));
          }
          if (!body) {
            return Promise.reject(new Error('模板存在空占位符'));
          }
          bodies.push(body);
          cursor = match.index + match[0].length;
          match = placeholder.exec(template);
        }
        const tail = template.slice(cursor);
        if (tail.includes('${') || tail.includes('}')) {
          return Promise.reject(new Error('模板存在未闭合的 ${ 或多余的 }'));
        }
        const seqCount = bodies.filter((item) => /^seq(?::|$)/i.test(item)).length;
        if (seqCount !== 1) {
          return Promise.reject(new Error('编码模板必须且只能包含一个 seq 段'));
        }
        return Promise.resolve();
      },
      trigger: 'blur',
    },
  ],
};

const statusOptions = ref<WebOption[]>([]);
const resetTypeOptions = ref<WebOption[]>([]);
const segmentTypeOptions = ref<WebOption[]>([]);

/** 常用日期格式（Java DateTimeFormatter 模式），仅选中 date 段时需要填写 */
const DATE_FORMAT_OPTIONS = [
  'yyyy',
  'yyyyMM',
  'yyyyMMdd',
  'yyMMdd',
  'yyyyMMddHH',
  'yyyyMMddHHmm',
  'yyyyMMddHHmmss',
  'yyyy-MM-dd',
];

/** 段类型默认占位符；后端新增段类型时回退为 ${type} */
const SEGMENT_SNIPPETS: Record<string, string> = {
  check: '${check:mod11}',
  code: '${code}',
  date: '${date:yyyyMMdd}',
  param: '${param:key}',
  prefix: '${prefix}',
  random: '${random:4}',
  seq: '${seq}',
};

/** 快捷添加标签短名称（web-options 的 name 是长说明，放 Tooltip） */
const SEGMENT_LABELS: Record<string, string> = {
  check: '校验位',
  code: '场景编码',
  date: '日期',
  param: '业务参数',
  prefix: '前缀',
  random: '随机位',
  seq: '流水号',
};

/** 模板块：一个占位符或一段静态文本，整块添加/删除，块内不可再插入字符 */
type PatternBlock = {
  id: number;
  kind: 'segment' | 'text';
  value: string;
};

let blockId = 0;
const patternBlocks = ref<PatternBlock[]>([]);
const draggingBlockIndex = ref<null | number>(null);
/** 静态文本块输入（整段添加，不允许包含 ${ 或 }） */
const textBlockInput = ref('');
/** 需要额外配置才能生成的段类型：date 选格式，param 填参数名 */
const pendingSegment = ref<'' | 'date' | 'param'>('');
const dateFormat = ref('yyyyMMdd');
const paramName = ref('key');

const dateSnippet = computed(
  () => `\${date:${dateFormat.value.trim() || 'yyyyMMdd'}}`,
);
const paramSnippet = computed(
  () => `\${param:${paramName.value.trim() || 'key'}}`,
);
const pendingSnippet = computed(() =>
  pendingSegment.value === 'date' ? dateSnippet.value : paramSnippet.value,
);

/** 把已有模板还原成块；历史畸形模板也拆成块，便于整块删除修正 */
function parsePatternToBlocks(template: string): PatternBlock[] {
  const blocks: PatternBlock[] = [];
  const regex = /\$\{[^}]*\}/g;
  let cursor = 0;
  let match = regex.exec(template);
  while (match) {
    if (match.index > cursor) {
      blocks.push({
        id: ++blockId,
        kind: 'text',
        value: template.slice(cursor, match.index),
      });
    }
    blocks.push({ id: ++blockId, kind: 'segment', value: match[0] });
    cursor = match.index + match[0].length;
    match = regex.exec(template);
  }
  if (cursor < template.length) {
    blocks.push({ id: ++blockId, kind: 'text', value: template.slice(cursor) });
  }
  return blocks;
}

/** 块没有可失焦的输入控件，需主动刷新校验，避免旧错误提示残留 */
function validatePattern() {
  const form = editFormRef.value;
  if (form?.validateFields) {
    void form.validateFields(['pattern']).catch(() => undefined);
  }
}

/** 块内容同步到表单字段（提交与校验仍走 editForm.pattern） */
function syncPattern() {
  editForm.pattern = patternBlocks.value.map((block) => block.value).join('');
  validatePattern();
}

/** 历史模板里残留的非法块：静态文本含 ${ / }，或占位符内嵌套 ${ */
function isBlockInvalid(block: PatternBlock) {
  return block.kind === 'text'
    ? block.value.includes('${') || block.value.includes('}')
    : block.value.slice(2).includes('${');
}

function addBlock(value: string, kind: PatternBlock['kind']) {
  patternBlocks.value.push({ id: ++blockId, kind, value });
  syncPattern();
}

function removeBlock(index: number) {
  patternBlocks.value.splice(index, 1);
  syncPattern();
}

function onBlockDragStart(index: number) {
  draggingBlockIndex.value = index;
}

function onBlockDrop(index: number) {
  const from = draggingBlockIndex.value;
  draggingBlockIndex.value = null;
  if (from === null || from === index) {
    return;
  }
  const blocks = [...patternBlocks.value];
  const [moved] = blocks.splice(from, 1);
  if (moved) {
    blocks.splice(index, 0, moved);
  }
  patternBlocks.value = blocks;
  syncPattern();
}

/** 静态文本整块添加，禁止在块里混入占位符边界字符 */
function addTextBlock() {
  const text = textBlockInput.value;
  if (!text) {
    message.warning('请输入静态文本');
    return;
  }
  if (text.includes('${') || text.includes('}')) {
    message.warning('静态文本块不能包含 ${ 或 }');
    return;
  }
  addBlock(text, 'text');
  textBlockInput.value = '';
}

/** 段类型 → 快捷标签文本 */
function segmentLabel(item: WebOption) {
  return SEGMENT_LABELS[item.code] ?? item.code;
}

/** 段类型 → 默认占位符 */
function segmentSnippet(code: string) {
  return SEGMENT_SNIPPETS[code] ?? `\${${code}}`;
}

/** 点选段类型：date/param 需先配置，其它段直接生成一个块 */
function onSegmentClick(code: string) {
  if (code === 'date' || code === 'param') {
    pendingSegment.value = pendingSegment.value === code ? '' : code;
    return;
  }
  pendingSegment.value = '';
  addBlock(segmentSnippet(code), 'segment');
}

/** 配置完成后生成 date / param 块 */
function confirmPendingSegment() {
  const value =
    pendingSegment.value === 'date'
      ? dateFormat.value.trim()
      : paramName.value.trim();
  if (!value) {
    message.warning(
      pendingSegment.value === 'date' ? '请选择或输入日期格式' : '请输入参数名',
    );
    return;
  }
  if (value.includes('${') || value.includes('}')) {
    message.warning('配置内容不能包含 ${ 或 }');
    return;
  }
  addBlock(pendingSnippet.value, 'segment');
  pendingSegment.value = '';
}

function resetForm() {
  editForm.id = undefined;
  editForm.name = '';
  editForm.code = '';
  editForm.owner = [];
  editForm.pattern = '';
  editForm.prefix = '';
  editForm.datePattern = '';
  editForm.seqLength = 5;
  editForm.seqStart = 1;
  editForm.step = 1;
  editForm.resetType = 'NONE';
  editForm.status = 'ENABLE';
  editForm.remark = '';
  patternBlocks.value = [];
  draggingBlockIndex.value = null;
  textBlockInput.value = '';
  pendingSegment.value = '';
  dateFormat.value = 'yyyyMMdd';
  paramName.value = 'key';
  editFormRef.value?.clearValidate?.();
}

watch(
  () => props.id,
  async (id) => {
    isEdit.value = id !== undefined && Number.isInteger(id) && id > 0;
    resetForm();
    if (!isEdit.value) {
      return;
    }
    loading.value = true;
    try {
      const detail = await getSeqnoSceneDetailApi({ id: id as number });
      editForm.id = detail.id;
      editForm.name = detail.name ?? '';
      editForm.code = detail.code ?? '';
      editForm.owner = detail.owner ?? [];
      editForm.pattern = detail.pattern ?? '';
      patternBlocks.value = parsePatternToBlocks(editForm.pattern);
      // 历史畸形模板打开时即时提示，配合红色块定位
      validatePattern();
      editForm.prefix = detail.prefix ?? '';
      editForm.datePattern = detail.datePattern ?? '';
      editForm.seqLength = detail.seqLength;
      editForm.seqStart = detail.seqStart;
      editForm.step = detail.step;
      editForm.resetType = detail.resetType ?? 'NONE';
      editForm.status = detail.status;
      editForm.remark = detail.remark ?? '';
    } catch {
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
getSeqnoSegmentTypeOptions().then((options) => {
  segmentTypeOptions.value = options;
});

/** 归属服务下拉：注册中心后端服务列表 */
const ownerOptions = ref<WebOption[]>([]);
const ownerLoading = ref(false);

/** 编辑时若原归属服务已下线，保留原值并追加到选项末尾，避免回显丢失 */
const ownerSelectOptions = computed<WebOption[]>(() => {
  const offline = (editForm.owner ?? []).filter(
    (value) => value && !ownerOptions.value.some((item) => item.code === value),
  );
  return [
    ...ownerOptions.value,
    ...offline.map((value) => ({ code: value, name: `${value}（已下线）` })),
  ];
});

/** 加载归属服务列表（失败时保留空列表，不阻断表单） */
async function loadOwnerOptions() {
  ownerLoading.value = true;
  try {
    ownerOptions.value = await getFoundationOwnerOptionsApi();
  } catch {
    message.error('后端服务列表加载失败');
  } finally {
    ownerLoading.value = false;
  }
}

onMounted(loadOwnerOptions);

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
    const params: SeqnoSceneUpsertParams = {
      name: trimText(editForm.name),
      code: trimText(editForm.code),
      owner: editForm.owner ?? [],
      // 空串即清空配置，后端按模板为空走兼容模式
      pattern: trimText(editForm.pattern),
      prefix: trimText(editForm.prefix),
      datePattern: trimText(editForm.datePattern),
      remark: trimText(editForm.remark),
      resetType: editForm.resetType,
      status: editForm.status as SeqnoStatus,
      ...(isEdit.value
        ? {
            id: editForm.id,
            seqLength: editForm.seqLength,
            seqStart: editForm.seqStart,
            step: editForm.step,
          }
        : {
            seqLength: editForm.seqLength ?? 5,
            seqStart: editForm.seqStart ?? 1,
            step: editForm.step ?? 1,
          }),
    };
    await upsertSeqnoSceneApi(params);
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
      :label-col="{ span: 6 }"
      :model="editForm"
      :rules="editRules"
      :wrapper-col="{ span: 18 }"
    >
      <Form.Item label="场景名称" name="name">
        <Input v-model:value="editForm.name" placeholder="如 订单号" />
      </Form.Item>
      <Form.Item
        label="场景编码"
        name="code"
        :extra="isEdit ? '编码全局唯一且不可修改，其它服务按此取号' : '全局唯一，其它服务按此取号'"
      >
        <Input
          v-model:value="editForm.code"
          :disabled="isEdit"
          placeholder="如 ORDER"
        />
      </Form.Item>
      <Form.Item label="状态" name="status">
        <Select
          v-model:value="editForm.status"
          placeholder="请选择状态"
          :options="statusOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
      </Form.Item>
      <Form.Item
        label="归属服务"
        name="owner"
        extra="可多选；服务下线时原值保留展示"
      >
        <Select
          v-model:value="editForm.owner"
          allow-clear
          :loading="ownerLoading"
          :max-tag-count="3"
          mode="multiple"
          :options="ownerSelectOptions.map((item) => ({ label: item.name, value: item.code }))"
          placeholder="请选择归属服务（可多选，选填）"
          show-search
        />
      </Form.Item>

      <div class="my-4 border-t border-dashed border-border"></div>
      <div class="mb-3 text-sm font-semibold">编码模板（推荐）</div>
      <Form.Item label="模板" name="pattern">
        <div
          class="flex min-h-[40px] flex-wrap items-center gap-1.5 rounded-md border border-border p-2"
        >
          <div
            v-for="(block, index) in patternBlocks"
            :key="block.id"
            class="flex cursor-move items-center gap-1 rounded border px-2 py-1 font-mono text-xs"
            :class="
              isBlockInvalid(block)
                ? 'border-red-400 bg-red-50'
                : block.kind === 'text'
                  ? 'border-dashed bg-muted'
                  : 'border-primary/40 bg-primary/5'
            "
            draggable="true"
            :title="block.kind === 'text' ? '静态文本块（整块删除重建）' : block.value"
            @dragover.prevent
            @dragstart="onBlockDragStart(index)"
            @drop="onBlockDrop(index)"
          >
            <span class="max-w-[220px] truncate">
              {{ block.kind === 'text' ? `文本: ${block.value}` : block.value }}
            </span>
            <Button size="small" type="text" @click="removeBlock(index)">×</Button>
          </div>
          <span v-if="!patternBlocks.length" class="text-xs text-muted-foreground">
            留空走兼容模式；点击下方标签添加块
          </span>
        </div>
        <div class="mt-2 flex flex-wrap items-center gap-1">
          <span class="mr-1 text-xs text-muted-foreground">添加段</span>
          <Tooltip
            v-for="item in segmentTypeOptions"
            :key="item.code"
            :title="`添加 ${segmentSnippet(item.code)}`"
          >
            <Tag
              class="cursor-pointer select-none"
              :color="pendingSegment === item.code ? 'blue' : undefined"
              @click="onSegmentClick(item.code)"
            >
              {{ segmentLabel(item) }}
            </Tag>
          </Tooltip>
        </div>
        <div class="mt-2 flex flex-wrap items-center gap-2">
          <Input
            v-model:value="textBlockInput"
            class="w-[180px]"
            placeholder="静态文本，如 -"
          />
          <Button size="small" @click="addTextBlock">添加文本块</Button>
        </div>
        <div
          v-if="pendingSegment"
          class="mt-2 flex flex-wrap items-center gap-2 rounded-md bg-muted p-2"
        >
          <span class="whitespace-nowrap text-xs text-muted-foreground">
            {{ pendingSegment === 'date' ? '日期格式' : '参数名' }}
          </span>
          <AutoComplete
            v-if="pendingSegment === 'date'"
            v-model:value="dateFormat"
            allow-clear
            class="w-[180px]"
            placeholder="如 yyyyMMdd"
            :options="DATE_FORMAT_OPTIONS.map((value) => ({ value }))"
          />
          <Input
            v-else
            v-model:value="paramName"
            class="w-[180px]"
            placeholder="如 channel"
          />
          <Button size="small" type="primary" @click="confirmPendingSegment">添加块</Button>
          <code class="text-xs text-muted-foreground">{{ pendingSnippet }}</code>
        </div>
        <template #extra>
          模板由块组成：整块添加/删除、拖拽排序，块内不可再插入字符；必须且只能包含一个 seq 段，留空走兼容模式
        </template>
      </Form.Item>

      <div class="my-4 border-t border-dashed border-border"></div>
      <div class="mb-3 text-sm font-semibold">兼容模式（模板留空时生效）</div>
      <Form.Item label="前缀" name="prefix">
        <Input v-model:value="editForm.prefix" placeholder="如 ORD" />
      </Form.Item>
      <Form.Item label="日期格式" name="datePattern">
        <Input v-model:value="editForm.datePattern" placeholder="如 yyyyMMdd，留空不拼接日期" />
      </Form.Item>
      <Form.Item label="流水位数" name="seqLength">
        <InputNumber v-model:value="editForm.seqLength" :min="1" :max="64" class="w-full" />
      </Form.Item>
      <Form.Item label="流水起始值" name="seqStart">
        <InputNumber v-model:value="editForm.seqStart" :min="0" class="w-full" />
      </Form.Item>
      <Form.Item label="步长" name="step">
        <InputNumber v-model:value="editForm.step" :min="1" class="w-full" />
      </Form.Item>

      <div class="my-4 border-t border-dashed border-border"></div>
      <Form.Item label="重置周期" name="resetType">
        <Select
          v-model:value="editForm.resetType"
          placeholder="请选择重置周期"
          :options="resetTypeOptions.map((item) => ({ label: item.name, value: item.code }))"
        />
        <template #extra>实际重置周期取「配置周期」与「模板日期精度」中较粗者</template>
      </Form.Item>
      <Form.Item label="备注" name="remark">
        <Input.TextArea
          v-model:value="editForm.remark"
          :auto-size="{ minRows: 2, maxRows: 4 }"
          placeholder="选填"
        />
      </Form.Item>
    </Form>
  </Spin>
</template>
