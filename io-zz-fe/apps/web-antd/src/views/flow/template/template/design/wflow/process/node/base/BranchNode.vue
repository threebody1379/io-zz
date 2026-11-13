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
    <el-tooltip
      v-if="showError"
      effect="dark"
      :content="errorInfo || '设置错误'"
      placement="top-start"
    >
      <el-icon class="w-node-err-tip" size="20">
        <WarningFilled />
      </el-icon>
    </el-tooltip>
    <div
      class="w-p-node-body"
      :class="{ 'w-node-editable': !readonly && !isDefault, 'w-node-err': showError }"
      :style="{ '---shadowColor': color }"
    >
      <div
        class="w-p-node-header"
        :style="{ 'background-color': isDefault ? '#a8abb2' : color }"
      >
        <div class="w-p-node-title">
          <el-icon v-if="!enableEdit" size="15">
            <component :is="headerIcon" />
          </el-icon>
          <input
            v-if="enableEdit"
            ref="nodeNameInput"
            v-model="_value.name"
            autofocus
            @blur="enableEdit = false"
          />
          <div v-else class="w-row-text" @click="() => { if (!readonly) enableEdit = true }">
            {{ _value.name }}
          </div>
        </div>
        <div class="w-p-node-extra">
          <el-text class="w-node-desc">{{ desc }}</el-text>
          <div v-if="!readonly && !isDefault" class="w-node-action">
            <el-icon v-if="moveLn" @click.stop="emit('moveL')">
              <ArrowLeft />
            </el-icon>
            <el-icon v-if="moveRn" @click.stop="emit('moveR')">
              <ArrowRight />
            </el-icon>
            <el-icon @click.stop="emit('copy')">
              <CopyDocument />
            </el-icon>
            <el-icon @click.stop="emit('delete')">
              <Close />
            </el-icon>
          </div>
        </div>
      </div>
      <div class="w-p-node-content" @click="$emit('select')">
        <el-text line-clamp="4">{{ content || placeholder }}</el-text>
        <el-icon class="w-p-node-click">
          <ArrowRight />
        </el-icon>
      </div>
    </div>
    <div class="w-p-node-add">
      <insert-btn v-if="!readonly" @insertNode="nd => emit('insertNode', nd)" />
    </div>
  </div>
</template>

<style scoped lang="less">
@import (reference) '../../../theme.less';

/* 分支头卡片：结构与普通节点（base/Node.vue）保持一致，额外保留复制与左右移动操作 */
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

      .w-p-node-title {
        display: flex;
        flex: 1;
        align-items: center;
        min-width: 0;

        .w-row-text {
          margin-left: 4px;
          overflow: hidden;
          text-overflow: ellipsis;
          white-space: nowrap;

          &:hover {
            text-decoration: underline;
          }
        }
      }

      input {
        width: calc(@node-width - 122px);
        margin-left: 4px;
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

      .w-p-node-extra {
        display: flex;
        flex: 0 0 auto;
        gap: 4px;
        align-items: center;
        justify-content: flex-end;
        min-width: 76px;
      }

      .w-node-desc {
        font-size: 12px;
        color: rgba(255, 255, 255, 0.76);
        white-space: nowrap;
      }

      .w-node-action {
        display: none;
        gap: 2px;
        align-items: center;
        color: #fff;

        & > .el-icon {
          cursor: pointer;
          transition: opacity 0.15s ease;

          &:hover {
            opacity: 0.75;
          }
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

    /* 可编辑分支头：悬停时把描述让位给复制/删除/移动操作 */
    &.w-node-editable:hover {
      .w-node-desc {
        display: none;
      }

      .w-node-action {
        display: flex;
      }
    }

    &:hover {
      border-color: var(---shadowColor, var(--el-border-color));
      box-shadow: 0 6px 16px rgba(0, 0, 0, 0.08);
      transform: translateY(-1px);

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
