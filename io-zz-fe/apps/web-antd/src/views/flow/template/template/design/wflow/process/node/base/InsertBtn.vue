<script setup>
import Nodes from "../../ProcessNodes.js";

const nodeList = Object.keys(Nodes)
    .filter(v => Nodes[v].name).map(v => {
      return {
        type: v,
        ...Nodes[v]
      }
    })

defineEmits(['insertNode'])
</script>

<template>
  <el-popover width="360" title="选择节点类型" placement="right-start" trigger="click">
    <template #reference>
      <el-button class="w-node-add-btn" type="primary" icon="plus" size="small" circle/>
    </template>
    <div class="w-node-options">
      <div v-for="node in nodeList" :key="node.type" @click="$emit('insertNode', node.type)">
        <span class="w-node-option__icon"
              :style="{ color: node.color, backgroundColor: `${node.color}1a` }">
          <el-icon size="16">
            <component :is="node.icon"/>
          </el-icon>
        </span>
        <span class="w-node-option__label">{{ node.name }}</span>
      </div>
    </div>
  </el-popover>
</template>

<style scoped lang="less">
.w-node-add-btn {
  z-index: 1;
  width: 22px;
  height: 22px;
  padding: 0;
  box-shadow: 0 2px 8px rgba(64, 158, 255, 0.35);
  transition: transform 0.15s ease, box-shadow 0.15s ease;

  &:hover {
    box-shadow: 0 4px 12px rgba(64, 158, 255, 0.45);
    transform: scale(1.08);
  }
}

.w-node-options {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;

  & > div {
    display: flex;
    gap: 8px;
    align-items: center;
    padding: 8px 10px;
    cursor: pointer;
    border: 1px solid var(--el-border-color-lighter);
    border-radius: 8px;
    transition: border-color 0.15s ease, background-color 0.15s ease;

    &:hover {
      background: var(--el-fill-color-light);
      border-color: var(--el-color-primary-light-5);
    }
  }

  .w-node-option__icon {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    width: 28px;
    height: 28px;
    border-radius: 8px;
  }

  .w-node-option__label {
    font-size: 13px;
    color: var(--el-text-color-regular);
  }
}
</style>
