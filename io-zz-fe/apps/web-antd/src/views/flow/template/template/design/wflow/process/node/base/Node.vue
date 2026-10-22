<script setup>
import {computed, nextTick, ref, watch} from "vue";
import InsertBtn from "./InsertBtn.vue";
import nodeMixin from "../../NodeMixin.js";

const props = defineProps({
  headerColor: String, //头部颜色
  headerIcon: String, //头部图标
  content: String, //节点内容
  readonly: Boolean, //是否禁用，不可编辑
  modelValue: Object, //节点对象,
  showError: Boolean, //是否显示错误状态
  errorInfo: String, //错误信息
  showClose: {
    default: true
  },
  showBody: {
    default: true
  },
  placeholder: {
    default: '请设置'
  }
})

const enableEdit = ref(false)
const nodeNameInput = ref()
const emit = defineEmits(nodeMixin.emits)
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
    <div :class="{'w-p-node-body': true, 'w-node-err': showError}" v-if="showBody"
         :style="{'---shadowColor': headerColor}">
      <div class="w-p-node-header" :style="{'background-color': headerColor}">
        <div>
          <el-icon size="15" v-if="!enableEdit">
            <component :is="headerIcon"/>
          </el-icon>
          <input ref="nodeNameInput" v-if="enableEdit" autofocus @blur="enableEdit = false" v-model="_value.name"/>
          <div class="w-row-text" v-else @click="() => {if(!readonly) enableEdit = true}">{{ _value.name }}</div>
        </div>
        <el-icon class="w-node-del" v-if="showClose && !readonly" @click="emit('delete')">
          <Close/>
        </el-icon>
      </div>
      <div class="w-p-node-content" @click="$emit('select')">
        <el-text line-clamp="4">{{ content || placeholder }}</el-text>
        <el-icon class="w-p-node-click">
          <ArrowRight/>
        </el-icon>
      </div>
    </div>
    <div class="w-p-node-add">
      <insert-btn v-if="!readonly" @insertNode="type => emit('insertNode', type)"/>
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

    .w-p-node-header {
      display: flex;
      gap: 6px;
      align-items: center;
      justify-content: space-between;
      height: 30px;
      padding: 0 10px;
      font-size: 12px;
      font-weight: 500;
      color: #fff;

      .w-row-text:hover {
        text-decoration: underline;
      }

      .w-node-del {
        display: none;
      }

      & > div {
        display: flex;
        align-items: center;
        min-width: 0;

        & > div {
          width: calc(@node-width - 52px);
          margin-left: 4px;
          overflow: hidden;
          font-size: 12px;
          text-overflow: ellipsis;
          white-space: nowrap;
        }
      }

      input {
        width: calc(@node-width - 52px);
        padding: 1px 6px;
        font-size: 12px;
        color: #fff;
        background: rgba(255, 255, 255, 0.18);
        border: none;
        border-radius: 6px;

        &:focus {
          outline: none;
        }
      }
    }

    .w-p-node-content {
      display: flex;
      align-items: center;
      justify-content: space-between;
      min-height: 52px;
      padding: 10px 12px;
      font-size: 13px;
      color: var(--el-text-color-regular);

      & > div {
        width: 92%;
        word-wrap: break-word;
      }
    }

    .w-p-node-click {
      flex-shrink: 0;
      color: var(--el-text-color-placeholder);
      transition:
        color 0.15s ease,
        transform 0.15s ease;
    }

    &:hover {
      border-color: var(---shadowColor, var(--el-border-color));
      box-shadow: 0 6px 16px rgba(0, 0, 0, 0.08);
      transform: translateY(-1px);

      .w-node-del {
        display: inline;
      }

      .w-p-node-click {
        color: var(--el-color-primary);
        transform: translateX(2px);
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
