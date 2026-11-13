/**
 * 流程表单设计器扩展组件
 * @description FcDesigner 内置组件里只有「计数器」，没有面向金额的输入项。这里注册一个
 * type=amount 的设计器组件（左侧面板「基础组件 → 金额」）：
 * - 设计器画布使用 ElementPlus 渲染引擎、表单详情预览使用全局 `<form-create>`（Ant Design Vue），
 *   两套引擎各注册一份实现（都是 InputNumber，固定两位小数）；
 * - 保存后条目 type=amount，命中后端 FormItem.Type.AMOUNT 白名单；
 * - 发起流程/审批填写时由 views/flow/instance/components/flow-form.vue 渲染为金额控件；
 * - 条件分支配置按 wflow/form-interface.ts 的映射识别为数字字段。
 */
import type { Component } from 'vue';

import formCreateAntd from '@form-create/ant-design-vue';
import FcDesigner from '@form-create/designer';
import { InputNumber } from 'ant-design-vue';
import { ElInputNumber } from 'element-plus';
import { defineComponent, h } from 'vue';

/** 金额控件类型码（与后端 FormItem.Type.AMOUNT 取值保持一致） */
const AMOUNT_TYPE = 'amount';

/** 生成设计器字段编码（风格与 form-create 内置 uniqueId 一致，避免与内置规则冲突） */
let fieldSeq = 0;
function uniqueField(): string {
  fieldSeq += 1;
  const random = Math.random().toString(36).slice(2, 5);
  return `F${random}${Date.now().toString(36)}${fieldSeq.toString(36)}c`;
}

/** 金额控件通用 props：值 / 禁用 / 占位提示（小数位固定两位，不开放配置） */
const amountProps = {
  disabled: { default: false, type: Boolean },
  modelValue: { default: undefined, type: [Number, String] },
  placeholder: { default: '请输入金额', type: String },
};

/** 设计器画布用：ElementPlus 金额输入 */
const ElementAmountInput = defineComponent({
  emits: ['update:modelValue'],
  inheritAttrs: false,
  name: 'FlowElementAmountInput',
  props: amountProps,
  setup(props, { attrs, emit }) {
    // 组件类型强转：element-plus 的 size 等 prop 联合类型与 Vue 3.5 h() 重载不完全兼容
    return () =>
      h(ElInputNumber as unknown as Component, {
        ...attrs,
        controlsPosition: 'right',
        disabled: props.disabled,
        modelValue: props.modelValue as number | undefined,
        placeholder: props.placeholder,
        precision: 2,
        style: 'width: 100%',
        'onUpdate:modelValue': (value: number | undefined) => {
          emit('update:modelValue', value);
        },
      });
  },
});

/** 表单预览/详情用：Ant Design Vue 金额输入 */
const AntdAmountInput = defineComponent({
  emits: ['update:modelValue'],
  inheritAttrs: false,
  name: 'FlowAntdAmountInput',
  props: amountProps,
  setup(props, { attrs, emit }) {
    // 组件类型强转：shallow 组件 props 联合类型与 Vue h() 重载不完全兼容
    return () =>
      h(InputNumber as unknown as Component, {
        ...attrs,
        disabled: props.disabled,
        placeholder: props.placeholder,
        precision: 2,
        style: 'width: 100%',
        value: props.modelValue as number | undefined,
        'onUpdate:value': (value: number | undefined) => {
          emit('update:modelValue', value);
        },
      });
  },
});

let registered = false;

/**
 * 注册流程表单设计器的扩展组件（金额输入框）
 * @description 幂等：需在设计器/表单预览渲染前调用一次（见 bootstrap.ts）
 */
export function registerFlowFormDesignerComponents(): void {
  if (registered) {
    return;
  }
  registered = true;
  // 设计器画布（ElementPlus 引擎）与设计器内预览
  FcDesigner.component(AMOUNT_TYPE, ElementAmountInput);
  // 全局 <form-create>（Ant Design Vue 引擎）：表单详情预览
  formCreateAntd.component(AMOUNT_TYPE, AntdAmountInput);
  // 左侧组件面板新增「金额」
  FcDesigner.addDragRule({
    event: ['change', 'blur', 'focus'],
    icon: 'icon-number',
    input: true,
    label: '金额',
    menu: 'main',
    name: AMOUNT_TYPE,
    props() {
      return [
        { field: 'disabled', title: '禁用', type: 'switch' },
        { field: 'placeholder', title: '占位提示', type: 'input' },
      ];
    },
    rule() {
      return {
        field: uniqueField(),
        info: '',
        props: { disabled: false, placeholder: '请输入金额' },
        title: '金额',
        type: AMOUNT_TYPE,
        $required: false,
      };
    },
    validate: ['number'],
  } as never);
}
