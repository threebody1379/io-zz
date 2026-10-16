<script setup lang="ts">
import type { FormStatus, FormUpsertParams } from '#/api';

import { nextTick, reactive, ref, watch } from 'vue';

import FcDesigner from '@form-create/designer';
import '@form-create/designer/src/style/index.css';
import '@form-create/designer/src/style/icon.css';
import 'element-plus/theme-chalk/index.css';

import { message, Spin } from 'ant-design-vue';

import { formItemToRule, getFormDetailApi, ruleToFormItem, upsertFormApi } from '#/api';

/** 待设计的表单 ID（设计功能仅面向已存在的表单） */
const props = defineProps<{
  id?: number;
}>();

const emit = defineEmits<{
  /** 保存成功（由父级关闭抽屉并刷新列表） */
  success: [];
}>();

/** 页面加载/保存中标记 */
const loading = ref(false);
const saving = ref(false);

/** FcDesigner 设计器实例（getRule/getOption/setRule/setOption） */
const designerRef = ref<InstanceType<typeof FcDesigner>>();

/** 缓存表单基础信息，保存设计时一并回传以免清空 */
const metaForm = reactive<{
  description?: string;
  name: string;
  status?: FormStatus;
}>({
  description: '',
  name: '',
  status: 'DRAFT',
});

watch(
  () => props.id,
  async (id) => {
    const valid = id !== undefined && Number.isInteger(id) && id > 0;
    if (!valid) {
      return;
    }
    loading.value = true;
    try {
      const detail = await getFormDetailApi(id as number);
      metaForm.name = detail.name ?? '';
      metaForm.description = detail.description ?? '';
      metaForm.status = detail.status ?? 'DRAFT';
      // 设计器回填需在组件挂载后执行（FcDesigner 回显规则与配置）
      await nextTick();
      const items = detail.items ?? [];
      const formProps = (detail.props ?? {}) as Record<string, unknown>;
      // 表单名称回显：设计器“表单属性”面板的“表单名称”绑定 option.formName，
      // 保存后落在 form.props.formName（designer getOption() 产物，随 props 落库）。
      // 已保存过设计配置时以 props.formName 为准；未保存过（新增表单后首次进入设计）时
      // 回退为业务表单名，避免打开设计器时名称为空
      const savedFormName = formProps.formName;
      formProps.formName =
        (typeof savedFormName === 'string' ? savedFormName : '') ||
        metaForm.name;
      designerRef.value?.setRule(items.map(formItemToRule) as never);
      designerRef.value?.setOption(formProps as never);
    } catch {
      message.error('表单详情加载失败');
    } finally {
      loading.value = false;
    }
  },
  { immediate: true },
);

/**
 * 提交表单设计（由抽屉底栏按钮调用）
 * @returns 是否保存成功（接口异常返回 false）
 */
async function submit(): Promise<boolean> {
  saving.value = true;
  try {
    // 收集 FcDesigner 设计产物：输入项结构化存入 items，全局配置存入 form.props
    const rule = (designerRef.value?.getRule() ?? []) as Record<string, any>[];
    const option = (designerRef.value?.getOption() ?? {}) as Record<
      string,
      unknown
    >;
    const items = rule
      .filter((r) => r && r.field)
      .map((r, i) => ruleToFormItem(r, i));
    const params: FormUpsertParams = {
      description: metaForm.description || undefined,
      // 仅更新设计产物；基础信息回传原值以免被覆盖
      id: props.id as number,
      items,
      name: metaForm.name,
      status: metaForm.status as FormStatus,
      props: option,
    };
    await upsertFormApi(params);
    message.success('表单设计已保存');
    emit('success');
    return true;
  } finally {
    saving.value = false;
  }
}

/** 暴露给抽屉底栏：保存中状态 + 提交方法 */
defineExpose({ saving, submit });
</script>

<template>
  <div class="relative h-full w-full overflow-hidden">
    <!-- 加载遮罩：只覆盖在画布区域，不额外增加说明信息 -->
    <div
      v-if="loading"
      class="absolute inset-0 z-10 flex items-center justify-center bg-white/80"
    >
      <Spin :spinning="true" />
    </div>

    <!-- 表单设计器：占满整个容器 -->
    <FcDesigner ref="designerRef" class="h-full w-full" />
  </div>
</template>

<style>
/*
 * FcDesigner 内部使用 ElementPlus 的 el-container/el-main/el-aside 做三栏布局。
 * 这里给出兜底布局样式，防止 theme-chalk 全量 CSS 因解析/加载时机问题未生效时
 * 出现“只剩左侧组件列表”的情况。
 */
.el-container {
  display: flex;
  flex-direction: row;
  flex: 1;
  flex-basis: auto;
  box-sizing: border-box;
  min-width: 0;
}

.el-container.is-vertical {
  flex-direction: column;
}

.el-aside {
  overflow: auto;
  box-sizing: border-box;
  flex-shrink: 0;
  width: var(--el-aside-width, 300px);
}

.el-main {
  display: block;
  flex: 1;
  flex-basis: auto;
  overflow: auto;
  box-sizing: border-box;
  padding: var(--el-main-padding, 20px);
}

.el-header,
.el-footer {
  flex-shrink: 0;
  box-sizing: border-box;
}

.el-header {
  height: var(--el-header-height, 60px);
  padding: var(--el-header-padding, 0 20px);
}

.el-footer {
  height: var(--el-footer-height, 60px);
  padding: var(--el-footer-padding, 0 20px);
}
</style>
