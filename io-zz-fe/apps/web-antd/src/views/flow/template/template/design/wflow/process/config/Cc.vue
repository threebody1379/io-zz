<script setup>
import {computed, ref} from "vue";
import nodeMixin from "../NodeMixin.js";
import WOrgTags from "../../common/WOrgTags.vue";
import WOrgPicker from "../../common/WOrgPicker.vue";

const props = defineProps({
  ...nodeMixin.props
})
const emit = defineEmits(nodeMixin.emits)
const _value = computed(nodeMixin.computed._value(props, emit))

const orgPicker = ref()
const orgPickerType = ref('org')
//选中的组织架构属性
const selectedOrg = ref([])
//抄送规则类型定义：抄送节点编译为无副作用服务任务，抄送人需在设计态确定，
//因此只开放「指定人员」；部门主管 / 系统角色等运行期解析规则待后端提供抄送人解析后开放
const types = [
  {label: '指定人员', type: 'ASSIGN_USER'}
]


function showOrgPicker(orgs, type) {
  orgPickerType.value = type
  selectedOrg.value = orgs
  orgPicker.value.open()
}

function selectOk(orgs) {
  console.log('选中', orgs)
  orgPicker.value.close()
  selectedOrg.value.length = 0
  selectedOrg.value.push(...orgs)
}
</script>

<template>
  <el-tabs>
    <el-tab-pane label="抄送人设置">
      <el-form label-position="top">
        <div class="w-node-rules">
          <el-text>👨‍⚖️ 设置抄送人规则</el-text>
          <div>
            <el-radio-group v-model="_value.props.ruleType" class="w-a-t-group">
              <el-radio v-for="type in types" :key="type.type" :label="type.label" :value="type.type"/>
            </el-radio-group>
            <el-divider style="margin: 5px 0 10px"/>
            <template v-if="_value.props.ruleType === 'ASSIGN_USER'">
              <el-button style="margin-bottom: 5px" @click="showOrgPicker(_value.props.assignUser, 'user')"
                         size="small" type="primary" icon="plus" plain>添加抄送人
              </el-button>
              <w-org-tags v-model="_value.props.assignUser"/>
            </template>
            <el-text v-else size="small" type="info">
              抄送规则「{{ _value.props.ruleType }}」暂不支持，请改选指定人员后再保存
            </el-text>
          </div>
        </div>
      </el-form>
    </el-tab-pane>
    <!-- 表单权限设置依赖 wflow 自研表单字段结构；本项目表单走 FcDesigner，暂不提供该页签 -->
    <w-org-picker ref="orgPicker" :type="orgPickerType" :selected="selectedOrg" multiple @ok="selectOk"/>
  </el-tabs>

</template>

<style lang="less" scoped>
@import (reference) '../../theme.less';
:deep(.w-a-t-group) {
  display: flex;
  flex-wrap: wrap;

  .el-radio {
    width: 112px;
    margin-bottom: 10px;
  }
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
