<script setup>
/**
 * 延迟器配置面板
 * @description 固定时长（数值 + 分钟/小时/天）或固定时间（日期时间，到点即流转）；
 * 两者互斥，切换方式时保留已填值，便于来回比较
 */
import { computed } from 'vue';
import nodeMixin from '../NodeMixin.js';

const props = defineProps({
  ...nodeMixin.props,
});
const emit = defineEmits(nodeMixin.emits);
const _value = computed(nodeMixin.computed._value(props, emit));

//时长单位
const timeUnits = [
  { label: '分钟', value: 'M' },
  { label: '小时', value: 'H' },
  { label: '天', value: 'D' },
];
</script>

<template>
  <el-tabs>
    <el-tab-pane label="延迟设置">
      <el-form label-position="top">
        <div class="w-node-rules">
          <el-text>⏱ 设置延迟规则</el-text>
          <div>
            <el-radio-group v-model="_value.props.mode">
              <el-radio-button value="DURATION">固定时长</el-radio-button>
              <el-radio-button value="DATETIME">固定时间</el-radio-button>
            </el-radio-group>
            <el-divider style="margin: 5px 0 10px" />
            <template v-if="_value.props.mode === 'DATETIME'">
              <el-form-item label="延迟到">
                <el-date-picker
                  v-model="_value.props.dateTime"
                  placeholder="请选择日期时间"
                  style="width: 100%"
                  type="datetime"
                  value-format="YYYY-MM-DDTHH:mm:ss"
                />
              </el-form-item>
              <el-text size="small" type="info">
                到达设定时间后自动流转到下一节点（按流程服务所在时区）
              </el-text>
            </template>
            <template v-else>
              <el-form-item label="延迟时长">
                <div class="w-delay-duration">
                  <el-input-number
                    v-model="_value.props.duration"
                    :min="1"
                    :precision="0"
                    style="flex: 1"
                  />
                  <el-select
                    v-model="_value.props.timeUnit"
                    style="width: 110px"
                  >
                    <el-option
                      v-for="unit in timeUnits"
                      :key="unit.value"
                      :label="unit.label"
                      :value="unit.value"
                    />
                  </el-select>
                </div>
              </el-form-item>
              <el-text size="small" type="info">
                流程到达本节点后，等待该时长再自动流转
              </el-text>
            </template>
          </div>
        </div>
      </el-form>
    </el-tab-pane>
  </el-tabs>
</template>

<style lang="less" scoped>
.w-delay-duration {
  display: flex;
  gap: 8px;
  width: 100%;
}

.w-node-rules {
  border-radius: 5px;
  overflow: hidden;
  border: 1px solid var(--el-border-color);
  margin-bottom: 20px;

  & > :first-child {
    display: inline-block;
    padding: 5px;
    width: 100%;
    background-color: var(--el-border-color);
  }

  & > :nth-child(2) {
    padding: 10px;
  }
}
</style>
