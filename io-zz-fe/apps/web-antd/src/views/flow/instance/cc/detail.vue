<script setup lang="ts">
/**
 * 申请单详情抽屉内容（抄送我的）
 * @description 按申请单ID加载实例数据，详情内容（单据信息 / 审批信息 / 流程图
 * 三个页签）复用共享组件 InstanceDetail；抄送只读，不提供审批操作。
 */
import type { InstanceDTO } from '#/api';

import { ref, watch } from 'vue';

import { Spin } from 'ant-design-vue';

import { getInstanceDetailApi } from '#/api';

import InstanceDetail from '../components/instance-detail.vue';

const props = defineProps<{
  /** 申请单 ID，undefined 时清空 */
  id?: number;
}>();

const loading = ref(false);
const detailData = ref<InstanceDTO | null>(null);

watch(
  () => props.id,
  async (id) => {
    loading.value = true;
    detailData.value = null;
    try {
      if (id === undefined || !Number.isInteger(id) || id <= 0) {
        return;
      }
      detailData.value = await getInstanceDetailApi(id);
    } catch {
      // 错误提示由请求层统一处理
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);
</script>

<template>
  <Spin :spinning="loading">
    <InstanceDetail v-if="detailData" :instance="detailData" />
  </Spin>
</template>
