<script setup>
/**
 * 条件行编辑
 * @description 一行内完成「类别 → 对象/字段 → 运算符 → 值」的选择：
 * - 发起人：本人/部门（属于/不属于）、角色（拥有/没有），值为组织选择器
 * - 表单：字段取自当前流程绑定的表单（form-interface 拍平），
 *   文本字段支持 等于/不等于/包含/不包含，数字字段支持 等于/不等于/大于/小于/大于等于/小于等于，
 *   单选/下拉字段支持 等于/不等于（值为字段候选项）
 */
import {computed, ref} from "vue";

import WOrgPicker from "../../../common/WOrgPicker.vue";
import WOrgTags from "../../../common/WOrgTags.vue";
import {_formFields} from "../../../form-interface";
import {CompareOptions, ProcessCondition} from "../../../utils/ConditionCompare.js";

const props = defineProps({
  modelValue: {
    type: Object,
    default: () => ({})
  }
})

const emit = defineEmits(['update:modelValue'])

const _value = computed({
  get() {
    return props.modelValue
  },
  set(val) {
    emit('update:modelValue', val)
  }
})

const orgPicker = ref()
const pickerType = ref('org')

/** 当前流程绑定表单中可用于条件的字段（文本/数字/单选） */
const fields = computed(() => _formFields.value)

/** 条件类别：INITIATOR / FORM */
const category = computed(() => _value.value.group || '')

/** 当前选中的表单字段（单选/下拉取值用其候选项） */
const selectedField = computed(() => fields.value.find(f => f.key === _value.value.symbol))

/** 单选/下拉候选值 */
const fieldOptions = computed(() => selectedField.value?.props?.options || [])

/** 当前类别与对象类型下的条件元数据（type：org / role / string / number / select） */
const conditionMeta = computed(() => {
  const cd = _value.value
  if (!cd.group || !cd.type) {
    return null
  }
  return (ProcessCondition[cd.group] || {})[cd.type] || null
})

/** 值类型：org / role / number / select / string */
const valueType = computed(() => {
  const meta = conditionMeta.value?.type
  if (meta) {
    return meta
  }
  // 表单字段类型未识别时按文本处理（兼容历史条件配置）
  return _value.value.group === 'FORM' && _value.value.type ? 'string' : ''
})

/** 当前类别与字段类型下可用的运算符 */
const compareOptions = computed(() => CompareOptions[valueType.value] || [])

/** 重置运算符与比较值（BT/IN 等历史结构一并清空） */
function resetCompare(defaultSymbol) {
  const cd = _value.value
  cd.compare = defaultSymbol
  cd.compareVal = []
}

/** 切换类别：清空后续选择 */
function onCategoryChange(group) {
  const cd = _value.value
  cd.group = group
  cd.type = null
  cd.symbol = null
  cd.name = [group === 'FORM' ? '表单' : '发起人', '']
  cd.compare = null
  cd.compareVal = []
  if (group === 'INITIATOR') {
    onInitiatorTypeChange('Org')
  }
}

/** 切换发起人对象 */
function onInitiatorTypeChange(type) {
  const cd = _value.value
  cd.type = type
  cd.name = ['发起人', type === 'Role' ? '角色' : '本人/部门']
  resetCompare(type === 'Role' ? 'HAS' : 'IN')
}

/** 选择表单字段：记录字段编码与值类型，运算符重置为「等于」 */
function onFieldChange(code) {
  const cd = _value.value
  const field = fields.value.find(f => f.key === code)
  if (!field) {
    cd.symbol = null
    cd.type = null
    cd.name = ['表单', '']
    cd.compare = null
    cd.compareVal = []
    return
  }
  cd.type = field.type
  cd.name = ['表单', field.name]
  resetCompare('EQ')
}

/** 切换运算符时清空旧值，避免类型不匹配（如数字切到包含） */
function onCompareChange() {
  _value.value.compareVal = []
}

function addOrg(type) {
  pickerType.value = type
  orgPicker.value.open()
}

function selectOk(orgs) {
  _value.value.compareVal = orgs
  orgPicker.value.close()
}
</script>

<template>
  <div class="w-cd-row">
    <el-select class="w-cd-cat" :model-value="category" placeholder="条件类别" @change="onCategoryChange">
      <el-option label="发起人" value="INITIATOR" />
      <el-option label="表单" value="FORM" />
    </el-select>

    <el-select
      v-if="category === 'INITIATOR'"
      class="w-cd-target"
      :model-value="_value.type"
      placeholder="选择对象"
      @change="onInitiatorTypeChange"
    >
      <el-option label="本人/部门" value="Org" />
      <el-option label="角色" value="Role" />
    </el-select>
    <el-select
      v-else-if="category === 'FORM'"
      v-model="_value.symbol"
      class="w-cd-target"
      no-data-text="暂无可用于条件的字段"
      placeholder="选择表单字段"
      @change="onFieldChange"
    >
      <el-option v-for="f in fields" :key="f.key" :label="f.name" :value="f.key" />
    </el-select>

    <template v-if="compareOptions.length > 0 && (category === 'INITIATOR' || _value.symbol)">
      <el-select v-model="_value.compare" class="w-cd-operator" placeholder="运算符" @change="onCompareChange">
        <el-option v-for="op in compareOptions" :key="op.symbol" :label="op.name" :value="op.symbol" />
      </el-select>

      <div class="w-cd-value">
        <template v-if="valueType === 'org' || valueType === 'role'">
          <el-button icon="Plus" round size="small" type="primary" @click="addOrg(valueType)">
            {{ valueType === 'role' ? '选择角色' : '选择人员/部门' }}
          </el-button>
          <WOrgTags v-model="_value.compareVal" />
        </template>
        <el-input
          v-else-if="valueType === 'number'"
          v-model="_value.compareVal[0]"
          clearable
          placeholder="请输入数字"
          type="number"
        />
        <el-select
          v-else-if="valueType === 'select' && fieldOptions.length > 0"
          v-model="_value.compareVal[0]"
          class="w-cd-select"
          clearable
          filterable
          placeholder="请选择选项"
        >
          <el-option v-for="opt in fieldOptions" :key="String(opt.value)" :label="opt.label" :value="opt.value" />
        </el-select>
        <el-input v-else v-model="_value.compareVal[0]" clearable placeholder="请输入比较值" />
      </div>
    </template>

    <el-text v-else-if="category === 'FORM'" type="info">请选择表单字段</el-text>
    <WOrgPicker ref="orgPicker" :selected="_value.compareVal" :type="pickerType" multiple @ok="selectOk" />
  </div>
</template>

<style scoped lang="less">
@import (reference) '../../../theme.less';

.w-cd-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  width: 100%;

  .w-cd-cat {
    flex-shrink: 0;
    width: 108px;
  }

  .w-cd-target {
    flex-shrink: 0;
    width: 160px;
  }

  .w-cd-operator {
    flex-shrink: 0;
    width: 120px;
  }

  .w-cd-value {
    display: flex;
    flex: 1 1 150px;
    flex-wrap: wrap;
    gap: 6px;
    align-items: center;
    min-width: 150px;

    .w-cd-select {
      flex: 1 1 150px;
      min-width: 150px;
    }
  }
}
</style>
