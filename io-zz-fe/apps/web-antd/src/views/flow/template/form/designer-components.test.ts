import formCreateAntd from '@form-create/ant-design-vue';
import FcDesigner from '@form-create/designer';
import { describe, expect, it } from 'vitest';

import { registerFlowFormDesignerComponents } from './designer-components';

describe('designer-components（金额输入框）', () => {
  it('注册后设计器画布与表单预览引擎都能解析 amount 组件', () => {
    registerFlowFormDesignerComponents();
    // 设计器画布（ElementPlus 引擎）
    expect(FcDesigner.designerForm.component('amount')).toBeTruthy();
    // 设计器预览（ElementPlus viewForm）
    expect(FcDesigner.formCreate.component('amount')).toBeTruthy();
    // 表单详情预览（Ant Design Vue 引擎）
    expect(formCreateAntd.component('amount')).toBeTruthy();
  });

  it('重复注册保持幂等', () => {
    expect(() => registerFlowFormDesignerComponents()).not.toThrow();
  });
});
