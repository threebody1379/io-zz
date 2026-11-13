<script setup>
/**
 * 表单字段权限配置（仅办理人节点）
 * @description 按当前流程绑定的表单字段逐项设置办理人权限：
 * - 只读：默认值，不在 modelValue 中存键，避免把默认态写进 BPMN
 * - 可编辑：办理人可修改，修改值随同意提交并覆盖流程变量
 * - 必填：可编辑 + 必填校验（前后端双校验）
 * - 隐藏：办理人不展示该字段，提交时忽略
 * 字段列表来自设计态表单（form-interface 的 _allFormFields）
 */
import { computed } from 'vue';

import { _allFormFields } from '../../../form-interface';

/** 权限枚举（与后端 FormFieldPermission 一致） */
const PERMISSIONS = [
  { label: '只读', value: 'READONLY', color: '' },
  { label: '可编辑', value: 'EDIT', color: 'success' },
  { label: '必填', value: 'REQUIRED', color: 'danger' },
  { label: '隐藏', value: 'HIDDEN', color: 'info' },
];

const props = defineProps({
  /** 字段编码 → 权限；缺省视为 READONLY */
  modelValue: { default: () => ({}), type: Object },
});
const emit = defineEmits(['update:modelValue']);

/** 当前流程绑定表单的全部可绑定字段 */
const fields = computed(() => _allFormFields.value);

/** 权限读写（只读是默认值，不落库） */
function permissionOf(code) {
  return props.modelValue?.[code] ?? 'READONLY';
}

function setPermission(code, value) {
  const source = props.modelValue ?? {};
  // 只读是默认值：切回只读时直接从配置中移除（不写动态 delete）
  const next = {};
  Object.keys(source).forEach((key) => {
    if (key !== code) {
      next[key] = source[key];
    }
  });
  if (value && value !== 'READONLY') {
    next[code] = value;
  }
  emit('update:modelValue', next);
}

/** 已配置的非默认权限数量（面板提示用） */
const changedCount = computed(() => Object.keys(props.modelValue ?? {}).length);
</script>

<template>
  <div class="w-field-permission">
    <el-alert class="mb-3" :closable="false" show-icon type="info">
      <template #title> 默认「只读」：未设置的字段，办理人只能查看 </template>
      <template #default>
        <span v-if="changedCount === 0">当前全部字段均为只读</span>
        <span v-else>已配置 {{ changedCount }} 个字段（其余只读）</span>
      </template>
    </el-alert>

    <el-empty
      v-if="fields.length === 0"
      description="该流程未绑定表单，无字段可配置"
    />

    <div v-else class="w-field-list">
      <div v-for="field in fields" :key="field.key" class="w-field-item">
        <div class="w-field-name" :title="field.name">{{ field.name }}</div>
        <el-select
          class="w-field-select"
          :model-value="permissionOf(field.key)"
          size="small"
          @update:model-value="(value) => setPermission(field.key, value)"
        >
          <el-option
            v-for="perm in PERMISSIONS"
            :key="perm.value"
            :label="perm.label"
            :value="perm.value"
          />
        </el-select>
      </div>
    </div>
  </div>
</template>

<style lang="less" scoped>
.w-field-list {
  max-height: 360px;
  overflow-y: auto;
  border: 1px solid var(--el-border-color);
  border-radius: 4px;
}

.w-field-item {
  display: flex;
  gap: 8px;
  align-items: center;
  padding: 6px 10px;

  & + & {
    border-top: 1px solid var(--el-border-color-lighter);
  }
}

.w-field-name {
  flex: 1;
  overflow: hidden;
  font-size: 13px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.w-field-select {
  width: 96px;
}
</style>
