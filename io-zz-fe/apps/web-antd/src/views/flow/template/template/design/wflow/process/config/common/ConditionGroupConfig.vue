<script setup>
/**
 * 条件组配置
 * @description 条件以行为单位直接编辑：点击「添加条件」即在组内新增一行，
 * 行内选择发起人或表单字段并配置运算符与值，不再弹出选择框
 */
import {computed} from "vue";

import ConditionItemConfig from "./ConditionItemConfig.vue";

const props = defineProps({
  name: {
    type: String,
    default: ''
  },
  modelValue: {
    type: Object,
    default: () => {
      return {}
    }
  }
})

const emit = defineEmits(['update:modelValue', 'delete'])
const _value = computed({
  get() {
    return props.modelValue
  },
  set(val) {
    emit('update:modelValue', val)
  }
})
/** 直接新增一行，类别/字段/运算符/值均在行内选择 */
function addCondition() {
  if (!Array.isArray(_value.value.conditions)) {
    _value.value.conditions = []
  }
  _value.value.conditions.push({
    id: `cd_${Date.now().toString(36)}${Math.random().toString(36).slice(2, 8)}`,
    group: null,
    type: null,
    symbol: null,
    name: [],
    compare: null,
    compareVal: []
  })
}

</script>

<template>
  <div class="w-condition-group">
    <div>
      <el-text>{{ name }}</el-text>
      <div>
        <el-text style="margin-right: 10px">组内条件关系:</el-text>
        <el-switch v-model="_value.logic" active-text="且" inactive-text="或" />
      </div>
      <div>
        <el-button icon="Plus" link type="primary" @click="addCondition">添加条件</el-button>
        <el-button icon="Delete" link type="danger" @click="$emit('delete')">删除</el-button>
      </div>
    </div>
    <div>
      <div v-if="!_value.conditions || _value.conditions.length === 0" class="w-cd-group-tip">
        <el-text>点击上方「添加条件」新增一行，选择发起人或表单字段</el-text>
      </div>
      <div class="w-cd-list">
        <div v-for="(cd, i) in _value.conditions || []" :key="cd.id || i" class="w-cd-item">
          <ConditionItemConfig v-model="_value.conditions[i]" />
          <el-icon class="w-cd-del" @click="_value.conditions.splice(i, 1)">
            <Delete />
          </el-icon>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped lang="less">
@import (reference) '../../../theme.less';
.w-condition-group {
  border-radius: 5px;
  overflow: hidden;
  border: 1px solid var(--el-border-color);
  margin-bottom: 20px;

  .w-cd-group-tip {
    text-align: center;
    padding: 10px 0;
  }

  & > :first-child {
    padding: 0 5px;
    display: flex;
    align-items: center;
    background-color: var(--el-border-color);

    & > :first-child {
      flex: 1;
    }

    & > :nth-child(2) {
      display: flex;
      align-items: center;
      margin-right: 100px;
    }
  }

  & > :nth-child(2) {
    padding: 10px;
  }
}

.w-cd-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.w-cd-item {
  display: flex;
  gap: 6px;
  align-items: flex-start;
  padding: 8px;
  background: var(--el-fill-color-lighter);
  border-radius: 6px;

  & > :first-child {
    flex: 1;
    min-width: 0;
  }

  .w-cd-del {
    flex-shrink: 0;
    padding: 3px;
    margin-top: 8px;
    color: var(--el-color-danger);
    cursor: pointer;
  }
}
</style>
