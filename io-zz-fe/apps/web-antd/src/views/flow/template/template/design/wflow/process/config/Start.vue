<script setup>
/**
 * 发起人节点配置
 * @description 上游此面板只有「表单权限设置」，依赖 wflow 自研表单字段；
 * 本项目表单由 FcDesigner 维护，这里改为说明性内容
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
    <el-form-item label="发起人">
      <el-text>发起人由流程发起时的当前登录人担任，无需配置。</el-text>
    </el-form-item>
    <el-form-item label="节点名称">
      <el-input v-model="_value.name"/>
    </el-form-item>
  </el-form>
</template>

<style lang="less" scoped>
@import (reference) '../../theme.less';
</style>
