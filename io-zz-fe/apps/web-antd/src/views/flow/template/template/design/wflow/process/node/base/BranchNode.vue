<script setup>
import {computed, nextTick, ref, watch} from "vue";
import InsertBtn from "./InsertBtn.vue";
import nodeMixin from "../../NodeMixin.js";

const props = defineProps({
  moveLn: Boolean,
  moveRn: Boolean,
  type: String, //节点类型
  color: String, //节点主题颜色
  headerIcon: String, //头部图标
  content: String, //节点内容
  readonly: Boolean, //是否禁用，不可编辑
  modelValue: Object, //节点名称
  showError: Boolean, //是否显示错误状态
  errorInfo: String, //错误信息
  isDefault: Boolean, //是否为默认节点
  placeholder: {
    default: '请设置'
  },
  desc: String //描述
})
const enableEdit = ref(false)
const nodeNameInput = ref()
const emit = defineEmits([...nodeMixin.emits, 'copy', 'moveL', 'moveR'])
const _value = computed(nodeMixin.computed._value(props, emit))

watch(enableEdit, () => {
  if (enableEdit.value) {
    nextTick(() => {
      nodeNameInput.value.focus()
    })
  }
})
</script>

<template>
  <div class="w-p-node">
    <el-tooltip v-if="showError" effect="dark" :content="errorInfo || '设置错误'" placement="top-start">
      <el-icon size="20" class="w-node-err-tip">
        <WarningFilled/>
      </el-icon>
    </el-tooltip>
    <div :class="{'w-p-node-body': true, 'w-node-err': showError}" :style="{'---shadowColor': color}">
      <div class="w-p-node-move" @click="emit('moveL')">
        <el-icon v-show="!readonly && moveLn && !isDefault">
          <ArrowLeft/>
        </el-icon>
      </div>
      <div style="flex: 1">
        <div class="w-p-node-header">
          <div :style="{'color': isDefault ? '#898989' : color}">
            <el-icon size="15" v-if="!enableEdit">
              <component :is="headerIcon"/>
            </el-icon>
            <input ref="nodeNameInput" v-if="enableEdit" autofocus @blur="enableEdit = false" v-model="_value.name"/>
            <div class="w-row-text" v-else @click="() => {if(!readonly) enableEdit = true}">{{ _value.name }}</div>
          </div>
          <div class="w-node-action" v-if="!readonly && !isDefault">
            <el-icon @click="emit('copy')">
              <CopyDocument/>
            </el-icon>
            <el-icon @click="emit('delete')">
              <Close/>
            </el-icon>
          </div>
          <el-text class="w-node-desc" type="info" size="small">{{ desc }}</el-text>
        </div>
        <div class="w-p-node-content" @click="$emit('select')">
          <el-text line-clamp="4">{{ content || placeholder }}</el-text>
        </div>
      </div>
      <div class="w-p-node-move" @click="emit('moveR')">
        <el-icon v-show="!readonly && moveRn && !isDefault">
          <ArrowRight/>
        </el-icon>
      </div>
    </div>
    <div class="w-p-node-add">
      <insert-btn v-if="!readonly" @insertNode="nd => emit('insertNode', nd)"/>
    </div>
  </div>
</template>

<style scoped lang="less">
@import (reference) '../../../theme.less';

.w-p-node {
  position: relative;
  width: @node-width;
  margin-bottom: 4px;

  .w-node-err-tip {
    position: absolute;
    top: 6px;
    right: -26px;
    color: var(--el-color-danger);
  }

  .w-p-node-body {
    display: flex;
    align-items: center;
    justify-content: space-between;
    overflow: hidden;
    cursor: pointer;
    background: var(--el-bg-color);
    border: 1px solid var(--el-border-color-lighter);
    border-radius: 10px;
    box-shadow: 0 1px 2px rgba(0, 0, 0, 0.04);
    transition:
      border-color 0.15s ease,
      box-shadow 0.15s ease,
      transform 0.15s ease;

    .w-p-node-move {
      display: flex;
      flex: 0 0 16px;
      align-items: center;
      align-self: stretch;
      justify-content: center;
      color: var(--el-text-color-placeholder);
      transition: color 0.15s ease, background-color 0.15s ease;

      &:hover {
        color: var(--el-color-primary);
        background: var(--el-fill-color-light);
      }
    }

    .w-p-node-header {
      display: flex;
      gap: 6px;
      align-items: center;
      justify-content: space-between;
      height: 28px;
      padding: 0 6px;
      font-size: 12px;
      font-weight: 500;

      .w-row-text:hover {
        text-decoration: underline;
      }

      .w-node-action {
        display: none;
        color: var(--el-text-color-secondary);

        & > * {
          margin: 2px;
        }
      }

      .w-node-desc {
        position: absolute;
        right: 10px;
      }

      & > div {
        display: flex;
        align-items: center;
        min-width: 0;

        & > div {
          width: calc(@node-width - 85px);
          margin-left: 4px;
          overflow: hidden;
          text-overflow: ellipsis;
          white-space: nowrap;
        }
      }

      input {
        width: calc(@node-width - 85px);
        padding: 1px 6px;
        font-size: 12px;
        border: 1px solid var(--el-border-color);
        border-radius: 6px;

        &:focus {
          border-color: var(--el-color-primary);
          outline: none;
        }
      }
    }

    .w-p-node-content {
      display: flex;
      align-items: center;
      justify-content: space-between;
      min-height: 48px;
      padding: 8px 10px;
      font-size: 13px;
      color: var(--el-text-color-regular);

      & > div {
        word-wrap: break-word;
      }
    }

    &:hover {
      border-color: var(---shadowColor, var(--el-border-color));
      box-shadow: 0 6px 16px rgba(0, 0, 0, 0.08);
      transform: translateY(-1px);

      .w-node-action {
        display: inline;
      }

      .w-node-desc {
        display: none;
      }
    }
  }

  .w-p-node-add {
    position: relative;
    display: flex;
    align-items: center;
    justify-content: center;
    height: @node-line-len;

    &::before {
      position: absolute;
      width: @node-line-width;
      height: @node-line-len;
      content: '';
      background: @node-line-color;
    }

    &::after {
      position: absolute;
      top: @node-line-len;
      left: 50%;
      width: 0;
      content: '';
      border-style: solid;
      border-width: 6px 5px 0;
      border-color: @node-line-color transparent transparent;
      transform: translateX(-50%);
    }
  }
}
</style>
