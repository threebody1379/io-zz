<script setup lang="ts">
import type { RuleObject } from 'ant-design-vue/es/form';

import type {
  SeqnoResetType,
  SeqnoSceneUpsertParams,
  SeqnoStatus,
  WebOption,
} from '#/api';

import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue';

import {
  AutoComplete,
  Button,
  Checkbox,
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

/** ${seq} 未显式指定位数时后端使用的默认位数 */
const DEFAULT_SEQ_LENGTH = 5;

const isEdit = ref(false);
const loading = ref(false);
const saving = ref(false);

const editFormRef = ref();

const trimText = (value?: string) => value?.trim() ?? '';

const editForm = reactive<{
  code: string;
  id?: number;
  name: string;
  owner: string[];
  pattern: string;
  remark: string;
  resetType?: SeqnoResetType;
  seqStart?: number;
  status?: SeqnoStatus;
  step?: number;
}>({
  id: undefined,
  name: '',
  code: '',
  owner: [],
  pattern: '',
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
          return Promise.reject(new Error('编码模板不能为空，请添加块'));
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
        const seqCount = bodies.filter((item) =>
          /^seq(?::|$)/i.test(item),
        ).length;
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
  prefix: '${prefix:ORD}',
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

/** 模板块：段块只读，文本块内容在块内编辑；整块添加/删除，块间不可插入占位符边界字符 */
type PatternBlock = {
  id: number;
  kind: 'segment' | 'text';
  value: string;
};

let blockId = 0;
const patternBlocks = ref<PatternBlock[]>([]);
/** 拖拽排序时记录来源块下标 */
const draggingBlockIndex = ref<null | number>(null);
/** 需要额外配置才能生成的段类型：date 选格式、param 填参数名、prefix 填前缀、seq 设位数/进制 */
const pendingSegment = ref<'' | 'date' | 'param' | 'prefix' | 'seq'>('');
const dateFormat = ref('yyyyMMdd');
const paramName = ref('key');
const prefixText = ref('ORD');
const seqUseDefault = ref(false);
const seqLengthArg = ref<number | undefined>(5);
const seqRadixArg = ref<number | undefined>(10);
const seqUpper = ref(false);

const dateSnippet = computed(
  () => `\${date:${dateFormat.value.trim() || 'yyyyMMdd'}}`,
);
const paramSnippet = computed(
  () => `\${param:${paramName.value.trim() || 'key'}}`,
);
/** 前缀文本内联在段参数里，不再依赖场景字段 */
const prefixSnippet = computed(
  () => `\${prefix:${prefixText.value.trim() || 'ORD'}}`,
);
/** 后端语法：${seq:长度:进制:U}，十进制且不大写时省略进制，勾选默认时回到 ${seq} */
const seqSnippet = computed(() => {
  if (seqUseDefault.value) {
    return '${seq}';
  }
  const len = seqLengthArg.value ?? 5;
  const radix = seqRadixArg.value ?? 10;
  const args = [String(len)];
  if (radix !== 10 || seqUpper.value) {
    args.push(String(radix));
  }
  if (seqUpper.value) {
    args.push('U');
  }
  return `\${seq:${args.join(':')}}`;
});
const pendingSnippet = computed(() =>
  pendingSegment.value === 'date'
    ? dateSnippet.value
    : pendingSegment.value === 'seq'
      ? seqSnippet.value
      : pendingSegment.value === 'prefix'
        ? prefixSnippet.value
        : paramSnippet.value,
);

/** 模板里已有的 seq 块下标；模板只能有一个 seq 段，配置时直接更新它 */
const seqBlockIndex = computed(() =>
  patternBlocks.value.findIndex(
    (block) =>
      block.kind === 'segment' && /^\$\{seq(?::[^}]*)?\}$/.test(block.value),
  ),
);
/** 模板含流水号段时才需要配置流水起始值/步长 */
const hasSeqSegment = computed(() => seqBlockIndex.value >= 0);
/** 模板含日期段时才需要配置重置周期 */
const hasDateSegment = computed(() =>
  patternBlocks.value.some(
    (block) =>
      block.kind === 'segment' && /^\$\{date(?::[^}]*)?\}$/.test(block.value),
  ),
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

/** 先添加空文本块，再在块内输入内容 */
function addTextBlock() {
  const id = ++blockId;
  patternBlocks.value.push({ id, kind: 'text', value: '' });
  syncPattern();
  void nextTick(() => {
    document
      .querySelector<HTMLInputElement>(`[data-block-id="${id}"] input`)
      ?.focus();
  });
}

/** 文本块内容变更：含 ${ / } 会标红并被模板校验拦截 */
function updateTextBlock(block: PatternBlock, value: string) {
  block.value = value;
  syncPattern();
}

/** 失焦时清掉没填内容的空文本块 */
function onTextBlockBlur(block: PatternBlock, index: number) {
  if (!block.value) {
    removeBlock(index);
  }
}

/** 段类型 → 快捷标签文本 */
function segmentLabel(item: WebOption) {
  return SEGMENT_LABELS[item.code] ?? item.code;
}

/** 段类型 → 默认占位符 */
function segmentSnippet(code: string) {
  return SEGMENT_SNIPPETS[code] ?? `\${${code}}`;
}

/** 编辑已有 seq 块时，把参数回填到配置面板 */
function fillSeqConfigFromBlock() {
  const block = patternBlocks.value[seqBlockIndex.value];
  if (!block) {
    seqUseDefault.value = false;
    seqLengthArg.value = DEFAULT_SEQ_LENGTH;
    seqRadixArg.value = 10;
    seqUpper.value = false;
    return;
  }
  const args =
    /^\$\{seq(?::([^}]*))?\}$/.exec(block.value)?.[1]?.split(':') ?? [];
  const len = Number(args[0]);
  const radix = Number(args[1]);
  seqUseDefault.value = args.length === 0;
  seqLengthArg.value =
    Number.isInteger(len) && len > 0 ? len : DEFAULT_SEQ_LENGTH;
  seqRadixArg.value = Number.isInteger(radix) && radix >= 2 ? radix : 10;
  seqUpper.value = args[2]?.toUpperCase() === 'U';
}

/** 点选段类型：date/param/prefix/seq 需先配置，其它段直接生成一个块 */
function onSegmentClick(code: string) {
  if (
    code === 'date' ||
    code === 'param' ||
    code === 'prefix' ||
    code === 'seq'
  ) {
    pendingSegment.value = pendingSegment.value === code ? '' : code;
    if (pendingSegment.value === 'seq') {
      fillSeqConfigFromBlock();
    }
    return;
  }
  pendingSegment.value = '';
  addBlock(segmentSnippet(code), 'segment');
}

/** 配置完成后生成/更新块 */
function confirmPendingSegment() {
  if (pendingSegment.value === 'seq') {
    if (!seqUseDefault.value) {
      const len = Number(seqLengthArg.value);
      const radix = Number(seqRadixArg.value);
      if (!Number.isInteger(len) || len < 1 || len > 64) {
        message.warning('流水位数须在 1..64');
        return;
      }
      if (!Number.isInteger(radix) || radix < 2 || radix > 36) {
        message.warning('流水进制须在 2..36');
        return;
      }
    }
    // 模板只能有一个 seq 段：已有则原地更新，否则追加新块
    const block = patternBlocks.value[seqBlockIndex.value];
    if (block) {
      block.value = seqSnippet.value;
      syncPattern();
    } else {
      addBlock(seqSnippet.value, 'segment');
    }
    pendingSegment.value = '';
    return;
  }
  const type = pendingSegment.value;
  const value =
    type === 'date'
      ? dateFormat.value.trim()
      : type === 'prefix'
        ? prefixText.value.trim()
        : paramName.value.trim();
  if (!value) {
    message.warning(
      type === 'date'
        ? '请选择或输入日期格式'
        : type === 'prefix'
          ? '请输入前缀文本'
          : '请输入参数名',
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
  editForm.seqStart = 1;
  editForm.step = 1;
  editForm.resetType = 'NONE';
  editForm.status = 'ENABLE';
  editForm.remark = '';
  patternBlocks.value = [];
  draggingBlockIndex.value = null;
  pendingSegment.value = '';
  dateFormat.value = 'yyyyMMdd';
  paramName.value = 'key';
  prefixText.value = 'ORD';
  seqUseDefault.value = false;
  seqLengthArg.value = DEFAULT_SEQ_LENGTH;
  seqRadixArg.value = 10;
  seqUpper.value = false;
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
      pattern: trimText(editForm.pattern),
      remark: trimText(editForm.remark),
      resetType: hasDateSegment.value ? editForm.resetType : 'NONE',
      status: editForm.status as SeqnoStatus,
      ...(isEdit.value
        ? {
            id: editForm.id,
            seqStart: editForm.seqStart,
            step: editForm.step,
          }
        : {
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
        :extra="
          isEdit
            ? '编码全局唯一且不可修改，其它服务按此取号'
            : '全局唯一，其它服务按此取号'
        "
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
          :options="
            statusOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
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
          :options="
            ownerSelectOptions.map((item) => ({
              label: item.name,
              value: item.code,
            }))
          "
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
            :data-block-id="block.id"
            class="flex items-center gap-1 rounded border px-2 py-1 font-mono text-xs"
            :class="
              isBlockInvalid(block)
                ? 'border-red-400 bg-red-50'
                : block.kind === 'text'
                  ? 'border-dashed bg-muted'
                  : 'border-primary/40 bg-primary/5'
            "
            draggable="true"
            :title="
              block.kind === 'text'
                ? '静态文本块（块内输入，整块删除）'
                : block.value
            "
            @dragover.prevent
            @dragstart="onBlockDragStart(index)"
            @drop="onBlockDrop(index)"
          >
            <span
              class="cursor-move select-none text-muted-foreground"
              title="拖拽排序"
            >
              ⋮⋮
            </span>
            <Input
              v-if="block.kind === 'text'"
              :id="`pattern-text-${block.id}`"
              :value="block.value"
              class="w-[140px] text-xs"
              placeholder="输入静态文本"
              size="small"
              @blur="onTextBlockBlur(block, index)"
              @update:value="(value) => updateTextBlock(block, String(value))"
            />
            <span v-else class="max-w-[220px] truncate">{{ block.value }}</span>
            <Button size="small" type="text" @click="removeBlock(index)"
              >×</Button
            >
          </div>
          <span
            v-if="!patternBlocks.length"
            class="text-xs text-muted-foreground"
          >
            模板必填；点击下方标签添加块
          </span>
        </div>
        <div class="mt-2 flex flex-wrap items-center gap-1">
          <span class="mr-1 text-xs text-muted-foreground">添加段</span>
          <Tooltip
            v-for="item in segmentTypeOptions"
            :key="item.code"
            :title="
              item.code === 'seq'
                ? '配置流水位数/进制，如 ${seq:6}'
                : item.code === 'prefix'
                  ? '配置内联前缀文本，如 ${prefix:ORD}'
                  : `添加 ${segmentSnippet(item.code)}`
            "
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
          <Button size="small" type="primary" @click="addTextBlock">
            + 添加文本块
          </Button>
          <span class="text-xs text-muted-foreground">
            先添加块，再在块内输入；块内容不允许 ${ 或 }
          </span>
        </div>
        <div
          v-if="pendingSegment"
          class="mt-2 flex flex-wrap items-center gap-2 rounded-md bg-muted p-2"
        >
          <template v-if="pendingSegment === 'seq'">
            <Checkbox v-model:checked="seqUseDefault">
              使用默认位数 5（${seq}）
            </Checkbox>
            <template v-if="!seqUseDefault">
              <span class="text-xs text-muted-foreground">位数</span>
              <InputNumber
                v-model:value="seqLengthArg"
                :max="64"
                :min="1"
                class="w-[90px]"
              />
              <Tooltip
                title="流水值按此进制重编码后左补 0，范围 2..36，10 以上用 0-9A-Z；位数不变时可发更多号（36 进制 5 位约 6046 万个，10 进制仅 10 万个）。默认 10 不写入模板，「大写」仅对 10 以上进制有可见效果"
              >
                <span
                  class="cursor-help text-xs text-muted-foreground underline decoration-dotted"
                >
                  进制
                </span>
              </Tooltip>
              <InputNumber
                v-model:value="seqRadixArg"
                :max="36"
                :min="2"
                class="w-[90px]"
              />
              <Checkbox v-model:checked="seqUpper">大写</Checkbox>
            </template>
          </template>
          <template v-else>
            <span class="whitespace-nowrap text-xs text-muted-foreground">
              {{
                pendingSegment === 'date'
                  ? '日期格式'
                  : pendingSegment === 'prefix'
                    ? '前缀文本'
                    : '参数名'
              }}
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
              v-else-if="pendingSegment === 'prefix'"
              v-model:value="prefixText"
              class="w-[180px]"
              placeholder="如 ORD"
            />
            <Input
              v-else
              v-model:value="paramName"
              class="w-[180px]"
              placeholder="如 channel"
            />
          </template>
          <Button size="small" type="primary" @click="confirmPendingSegment">
            {{
              pendingSegment === 'seq' && seqBlockIndex >= 0
                ? '更新块'
                : '添加块'
            }}
          </Button>
          <code class="text-xs text-muted-foreground">{{
            pendingSnippet
          }}</code>
        </div>
        <template #extra>
          模板必填，由块组成：段块点选添加、文本块添加后在块内输入，整块删除/拖拽排序；点「前缀」可内联前缀文本、点「流水号」可设位数/进制；文本块不允许
          ${ 或 }；必须且只能包含一个 seq 段
        </template>
      </Form.Item>

      <div class="my-4 border-t border-dashed border-border"></div>
      <template v-if="hasSeqSegment || hasDateSegment">
        <div class="mb-3 text-sm font-semibold">发号参数</div>
        <div class="mb-3 text-xs text-muted-foreground">
          编码由模板渲染，模板必填；以下为发号运行时参数，与编码文本无关
        </div>
      </template>
      <Form.Item
        v-if="hasSeqSegment"
        label="流水起始值"
        name="seqStart"
        extra="新建场景或周期重置归零后，从这个值开始"
      >
        <InputNumber
          v-model:value="editForm.seqStart"
          :min="0"
          class="w-full"
        />
      </Form.Item>
      <Form.Item
        v-if="hasSeqSegment"
        label="步长"
        name="step"
        extra="每次取号的递增值，批量取号按步长连续生成"
      >
        <InputNumber v-model:value="editForm.step" :min="1" class="w-full" />
      </Form.Item>

      <template v-if="hasDateSegment">
        <div class="my-4 border-t border-dashed border-border"></div>
        <Form.Item
          label="重置周期"
          name="resetType"
          extra="实际重置周期取「配置周期」与「模板日期精度」中较粗者"
        >
          <Select
            v-model:value="editForm.resetType"
            placeholder="请选择重置周期"
            :options="
              resetTypeOptions.map((item) => ({
                label: item.name,
                value: item.code,
              }))
            "
          />
        </Form.Item>
      </template>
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
