<script setup>
/**
 * 并行分支节点配置
 * @description 并行分支头没有业务规则：由并行网关拆分，所有分支同时流转、
 * 全部办理完成后汇聚。此面板用于重命名分支并说明执行/汇聚规则；
 * 分支的增删、复制与排序仍在设计画布上操作。
 */
import {computed} from "vue";

import nodeMixin from "../NodeMixin.js";

const props = defineProps({
  ...nodeMixin.props
})
const emit = defineEmits(nodeMixin.emits)
const _value = computed(nodeMixin.computed._value(props, emit))

</script>

<template>
  <el-form label-position="top">
    <el-form-item label="分支名称">
      <el-input
        v-model="_value.name"
        clearable
        maxlength="20"
        placeholder="请输入分支名称"
        show-word-limit
      />
    </el-form-item>
    <el-form-item label="执行方式">
      <el-text>进入并行分支后，所有分支同时流转，各分支的审批人互不影响。</el-text>
    </el-form-item>
    <el-form-item label="汇聚规则">
      <el-text>所有分支都办理完成后，流程才会继续进入下一个节点。</el-text>
    </el-form-item>
    <el-alert
      :closable="false"
      show-icon
      title="分支的添加、复制、删除与排序请在设计画布中操作"
      type="info"
    />
  </el-form>
</template>

<style lang="less" scoped>
@import (reference) '../../theme.less';
</style>
