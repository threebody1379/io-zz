<script setup>
/**
 * wflow 审批流程设计器（钉钉 / 飞书式节点串）
 * @description 移植自 wflow-web-next（Vue3 + element-plus），保留原有交互：
 * 节点卡片纵向串联、分支并排渲染、右侧抽屉配置；数据结构见 model-adapter.ts
 * 说明：上游为 JS 源码，这里保持不加 lang="ts"，避免为数百处隐式 any 补类型
 */
import { computed, onBeforeMount, onBeforeUnmount, onMounted, ref } from 'vue';

import { ElMessage } from 'element-plus';

import 'element-plus/theme-chalk/index.css';

import nodeType, { NodeComponentConfigs } from './process/ProcessNodes.js';
import ProcessRender from './process/ProcessRender.vue';

const props = defineProps({
  active: {
    default: false
  },
  //表单字段列表
  formItems: {
    type: Array,
    default: () => {
      return []
    }
  },
  //流程json
  modelValue: {
    type: Array,
    default: () => {
      return []
    }
  }
})

//加载的时候判断，赋默认值
onBeforeMount(() => {
  if (processData.value.length === 0){
    processData.value = [nodeType.Start.create()]
  }
})

const processData = computed({
  get() {
    return props.modelValue
  },
  set(val) {
    emit('update:modelValue', val)
  }
})

defineExpose({validate})
const emit = defineEmits(['update:modelValue'])

//缩放比例
const zoom = ref(100)
//选中的节点
const activeNode = ref({})
const showInput = ref(false)
const nodeConfVisible = ref(false)
//流程图ref
const processRender = ref()
//是否按下ctrl
let ctrlPressed = false

//配置面板宽度
const configWidth = computed(() => {
  return activeNode.value.type === "Exclusive" ? 600 : 500
})

//当前节点的配置面板；未注册面板的节点由抽屉内的通用说明兜底
const activeNodeConfig = computed(() => NodeComponentConfigs[activeNode.value.type])

function selectNode(node) {
  activeNode.value = node
  //切换节点时退出抽屉标题的编辑态，避免输入框残留
  showInput.value = false
  nodeConfVisible.value = true
}

function doZoom(sc) {
  if ((zoom.value > 30 && zoom.value < 150)
      || (zoom.value <= 30 && sc > 0)
      || (zoom.value >= 150 && sc < 0)){
    zoom.value += sc
  }else {
    ElMessage.warning("缩放已经到极限了😥")
  }
}

function keyDown(event) {
  if (event.ctrlKey) {
    ctrlPressed = true;
    document.addEventListener('wheel', mouseWheel, {passive: false});
  }
}

function keyUp(event) {
  if (event.key === "Control") {
    ctrlPressed = false;
    document.removeEventListener('wheel', mouseWheel);
  }
}

function mouseWheel(event) {
  if (ctrlPressed && props.active) {
    // 阻止默认的缩放行为
    event.preventDefault();
    // 获取滚动方向，向上为正，向下为负
    const delta = Math.sign(event.deltaY);
    doZoom(delta * -5)
  }
}

onMounted(() => {
  document.addEventListener('keydown', keyDown);
  document.addEventListener('keyup', keyUp);
})

onBeforeUnmount(() => {
  document.removeEventListener('keydown', keyDown);
  document.removeEventListener('keyup', keyUp);
  document.removeEventListener('wheel', mouseWheel);
})

function validate(){
  return processRender.value.validate()
}

</script>

<template>
  <div class="w-process-designer">
    <div class="w-p-d-operation">
      <div class="w-p-d-operation-zoom">
        <el-button icon="Minus" size="small" circle @click="doZoom(-5)" />
        <span>{{ zoom }}%</span>
        <el-button icon="Plus" size="small" circle @click="doZoom(5)" />
      </div>
    </div>
    <process-render ref="processRender" :style="`transform: scale(${zoom / 100})`" v-model="processData" :readonly="false" @select="selectNode"/>
    <el-drawer class="w-drawer" :size="configWidth" :title="activeNode.name" v-model="nodeConfVisible" @close="validate">
      <template #header>
        <div>
          <el-input autofocus v-model="activeNode.name" v-show="showInput" style="width: 300px" @blur="showInput = false"></el-input>
          <el-link v-show="!showInput" @click="showInput = true" style="font-size: medium;">
            <el-icon style="margin-right: 10px"><edit/></el-icon>
            {{ activeNode.name }}
          </el-link>
        </div>
      </template>
      <component v-if="activeNodeConfig" v-model="activeNode" :formItems="formItems" :is="activeNodeConfig" />
      <div v-else class="w-node-config-empty">
        <el-empty description="该节点无需额外配置，可在此修改名称" :image-size="72" />
        <el-form label-position="top">
          <el-form-item label="节点名称">
            <el-input v-model="activeNode.name" clearable placeholder="请输入节点名称" />
          </el-form-item>
        </el-form>
      </div>
    </el-drawer>
  </div>
</template>

<style lang="less" scoped>
@import (reference) './theme.less';
.w-process-designer {
  position: relative;
  display: inline-block;
  min-width: 100%;
  min-height: 100%;
  padding-bottom: 56px;

  /* 缩放控件：贴在滚动容器底部右侧，滚动时保持可见 */
  .w-p-d-operation {
    position: sticky;
    bottom: 16px;
    z-index: 10;
    display: flex;
    justify-content: flex-end;
    height: 0;
    padding-right: 28px;

    .w-p-d-operation-zoom {
      display: inline-flex;
      align-items: center;
      height: 34px;
      padding: 0 8px;
      background: var(--el-bg-color);
      border: 1px solid var(--el-border-color-lighter);
      border-radius: 999px;
      box-shadow: 0 4px 14px rgba(0, 0, 0, 0.08);

      span {
        min-width: 44px;
        padding: 0 4px;
        font-size: 12px;
        color: var(--el-text-color-secondary);
        text-align: center;
        font-variant-numeric: tabular-nums;
      }

      :deep(.el-button) {
        width: 24px;
        height: 24px;
        font-size: 12px;
      }
    }
  }
}
</style>

<style lang="less">
/* 节点错误态、抽屉内边距等全局规则，只在这里引入一次 */
@import './style.less';
</style>
