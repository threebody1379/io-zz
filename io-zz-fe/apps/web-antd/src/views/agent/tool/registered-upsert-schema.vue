<script setup lang="ts">
/**
 * 友好的工具入参/出参 Schema 编辑器。
 * 对外以 v-model 暴露标准 JSON Schema 对象（{ type:'object', properties, required }），
 * 内部用「字段行」表单维护：字段名 / 类型 / 描述 / 必填 / 默认值 / 枚举值，
 * 免去手写 JSON Schema 的门槛，最终再转成模型所需的 JSON Schema。
 */
import { ref, watch } from 'vue';

import type { ToolJsonSchema } from '#/api';

import { Button, Checkbox, Input, Select } from 'ant-design-vue';

type FieldType = 'string' | 'integer' | 'number' | 'boolean';

interface SchemaField {
  name: string;
  type: FieldType;
  description: string;
  required: boolean;
  /** 默认值（原样字符串，按其类型在组装时转换） */
  default?: string;
  /** 枚举值，逗号分隔 */
  enumText?: string;
}

const props = defineProps<{ modelValue?: null | ToolJsonSchema }>();
const emit = defineEmits<{ 'update:modelValue': [value: ToolJsonSchema | undefined] }>();

const FIELD_TYPES: { label: string; value: FieldType }[] = [
  { label: '字符串 string', value: 'string' },
  { label: '整数 integer', value: 'integer' },
  { label: '数字 number', value: 'number' },
  { label: '布尔 boolean', value: 'boolean' },
];

function schemaToFields(schema?: null | ToolJsonSchema): SchemaField[] {
  if (!schema || typeof schema !== 'object') {
    return [];
  }
  const propsObj = schema.properties;
  if (!propsObj || typeof propsObj !== 'object') {
    return [];
  }
  const properties = propsObj as Record<string, Record<string, unknown>>;
  const required = Array.isArray(schema.required)
    ? (schema.required as unknown[]).filter((v): v is string => typeof v === 'string')
    : [];
  return Object.entries(properties).map(([name, prop]) => ({
    name,
    type: (prop.type as FieldType) ?? 'string',
    description: typeof prop.description === 'string' ? prop.description : '',
    required: required.includes(name),
    default: prop.default !== undefined ? String(prop.default) : '',
    enumText: Array.isArray(prop.enum)
      ? (prop.enum as unknown[]).map((v) => String(v)).join(',')
      : '',
  }));
}

function coerceDefault(type: FieldType, raw?: string): unknown {
  if (raw === undefined || raw === '') {
    return undefined;
  }
  if (type === 'integer' || type === 'number') {
    const n = Number(raw);
    return Number.isNaN(n) ? raw : n;
  }
  if (type === 'boolean') {
    return raw === 'true';
  }
  return raw;
}

function fieldsToSchema(list: SchemaField[]): ToolJsonSchema | undefined {
  const properties: Record<string, Record<string, unknown>> = {};
  const required: string[] = [];
  for (const f of list) {
    if (!f.name?.trim()) {
      continue;
    }
    const prop: Record<string, unknown> = { type: f.type };
    if (f.description?.trim()) {
      prop.description = f.description.trim();
    }
    const def = coerceDefault(f.type, f.default);
    if (def !== undefined) {
      prop.default = def;
    }
    if (f.enumText?.trim()) {
      prop.enum = f.enumText
        .split(',')
        .map((s) => s.trim())
        .filter(Boolean);
    }
    properties[f.name.trim()] = prop;
    if (f.required) {
      required.push(f.name.trim());
    }
  }
  if (Object.keys(properties).length === 0) {
    return undefined;
  }
  const schema: ToolJsonSchema = { type: 'object', properties };
  if (required.length) {
    schema.required = required;
  }
  return schema;
}

const fields = ref<SchemaField[]>(schemaToFields(props.modelValue));

/** 内部改动标记，避免 emit 回灌触发 modelValue watch 造成循环 */
const internal = ref(false);

watch(
  fields,
  (val) => {
    internal.value = true;
    emit('update:modelValue', fieldsToSchema(val));
  },
  { deep: true },
);

watch(
  () => props.modelValue,
  (val) => {
    if (internal.value) {
      internal.value = false;
      return;
    }
    fields.value = schemaToFields(val);
  },
);

function addField() {
  fields.value.push({
    name: '',
    type: 'string',
    description: '',
    required: false,
    default: '',
    enumText: '',
  });
}

function removeField(idx: number) {
  fields.value.splice(idx, 1);
}
</script>

<template>
  <div class="schema-editor">
    <div class="schema-editor__head mb-2 flex items-center justify-between">
      <span class="text-xs text-muted-foreground">
        每行定义一个字段，将自动组装为 JSON Schema（type:object）
      </span>
      <Button size="small" type="dashed" @click="addField">+ 添加字段</Button>
    </div>

    <div
      v-if="fields.length === 0"
      class="mb-2 rounded border border-dashed border-muted-foreground/30 p-3 text-center text-xs text-muted-foreground"
    >
      暂无字段，点击下方「添加字段」开始定义入参
    </div>

    <div v-for="(f, idx) in fields" :key="idx" class="schema-editor__row mb-2 flex flex-wrap items-center gap-2">
      <Input
        v-model:value="f.name"
        class="w-36"
        placeholder="字段名"
      />
      <Select
        v-model:value="f.type"
        class="w-36"
        :options="FIELD_TYPES"
      />
      <Input
        v-model:value="f.description"
        class="min-w-48 flex-1"
        placeholder="字段描述（给模型看）"
      />
      <Checkbox v-model:checked="f.required">必填</Checkbox>
      <Input
        v-model:value="f.default"
        class="w-28"
        placeholder="默认值"
      />
      <Input
        v-model:value="f.enumText"
        class="w-40"
        placeholder="枚举,逗号分隔"
      />
      <Button danger size="small" @click="removeField(idx)">删除</Button>
    </div>
  </div>
</template>
