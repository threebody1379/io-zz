<script setup>
/**
 * 延迟器节点（画布卡片）
 * @description 支持两种延迟方式：
 * - 固定时长：流程到达本节点后等待指定时长（分钟/小时/天）再自动流转；
 * - 固定时间：到指定日期时间点后自动流转。
 * 编译为 BPMN 定时器中间捕获事件（timerEventDefinition），由 Flowable 异步执行器触发。
 */
import Node from './base/Node.vue';
import { computed, ref } from 'vue';
import nodeMixin from '../NodeMixin.js';

const props = defineProps({
  ...nodeMixin.props,
});
const emit = defineEmits(nodeMixin.emits);
const _value = computed(nodeMixin.computed._value(props, emit));
const showErr = ref(false);
const errInfo = ref(null);

/** 时长单位 → 中文 */
const UNIT_LABELS = { D: '天', H: '小时', M: '分钟' };

const content = computed(() => {
  const prop = _value.value.props || {};
  if (prop.mode === 'DATETIME') {
    return prop.dateTime
      ? `延迟至 ${String(prop.dateTime).replace('T', ' ').slice(0, 16)} 后继续`
      : '请设置延迟时间';
  }
  const duration = Number(prop.duration);
  if (!Number.isFinite(duration) || duration <= 0) {
    return '请设置延迟时长';
  }
  return `延迟 ${duration} ${UNIT_LABELS[prop.timeUnit] || '小时'}后继续`;
});

defineExpose({ validate });
function validate(errs) {
  showErr.value = true;
  const prop = _value.value.props || {};
  if (prop.mode === 'DATETIME') {
    if (!prop.dateTime) {
      errInfo.value = '未设置延迟时间';
      errs.push(`${_value.value.name} 节点未设置延迟时间`);
      return;
    }
  } else if (!(Number(prop.duration) > 0)) {
    errInfo.value = '未设置延迟时长';
    errs.push(`${_value.value.name} 节点未设置延迟时长`);
    return;
  }
  showErr.value = false;
}
</script>

<template>
  <node
    v-model="_value"
    :readonly="readonly"
    :show-error="showErr"
    :error-info="errInfo"
    header-color="#0ea5e9"
    header-icon="Clock"
    :content="content"
    @select="emit('select', modelValue)"
    @insertNode="(type) => emit('insertNode', branch, index, type)"
    @delete="emit('delete', branch, index)"
  />
</template>
