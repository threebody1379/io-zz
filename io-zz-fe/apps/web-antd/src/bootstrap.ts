import { createApp, watchEffect } from 'vue';

import { registerAccessDirective } from '@vben/access';
import { registerLoadingDirective } from '@vben/common-ui/es/loading';
import { preferences } from '@vben/preferences';
import { initStores } from '@vben/stores';
import '@vben/styles';
import '@vben/styles/antd';

import { useTitle } from '@vueuse/core';

import { $t, setupI18n } from '#/locales';

import { initComponentAdapter } from './adapter/component';
import { initSetupVbenForm } from './adapter/form';
import App from './app.vue';
import { router } from './router';

// 流程表单设计器：form-create（Ant Design Vue 渲染引擎）+ FcDesigner（可视化设计器）
import formCreate from '@form-create/ant-design-vue';
import FcDesigner from '@form-create/designer';
// FcDesigner 内部模板大量直接使用 <el-* />，需要在应用级别全局注册 ElementPlus 组件
import ElementPlus from 'element-plus';

// wflow 流程设计器（钉钉式节点串）用到的 ElementPlus 图标，模板以组件名引用
import { installWflowIcons } from './views/flow/template/template/design/wflow/icons';
// 流程表单设计器扩展组件（金额输入框）
import { registerFlowFormDesignerComponents } from './views/flow/template/form/designer-components';

async function bootstrap(namespace: string) {
  // 初始化组件适配器
  await initComponentAdapter();

  // 初始化表单组件
  await initSetupVbenForm();

  // // 设置弹窗的默认配置
  // setDefaultModalProps({
  //   fullscreenButton: false,
  // });
  // // 设置抽屉的默认配置
  // setDefaultDrawerProps({
  //   zIndex: 1020,
  // });

  const app = createApp(App);

  // 注册v-loading指令
  registerLoadingDirective(app, {
    loading: 'loading', // 在这里可以自定义指令名称，也可以明确提供false表示不注册这个指令
    spinning: 'spinning',
  });

  // 国际化 i18n 配置
  await setupI18n(app);

  // 配置 pinia-tore
  await initStores(app, { namespace });

  // 安装权限指令
  registerAccessDirective(app);

  // 初始化 tippy
  const { initTippy } = await import('@vben/common-ui/es/tippy');
  initTippy(app);

  // 配置路由及路由守卫
  app.use(router);

  // 配置Motion插件
  const { MotionPlugin } = await import('@vben/plugins/motion');
  app.use(MotionPlugin);

  // 注册 form-create 渲染引擎（提供全局 <form-create> 组件，用于表单预览）与 FcDesigner 设计器
  app.use(formCreate);
  app.use(FcDesigner);
  // 注册流程表单设计器扩展组件（金额输入框）：须在设计器/表单预览渲染前完成
  registerFlowFormDesignerComponents();
  // 全局注册 ElementPlus 组件：FcDesigner 内部模板直接使用的 <el-container>/<el-main>/<el-aside> 等需要它
  app.use(ElementPlus);
  // 注册 wflow 流程设计器图标（<Close />、<component :is="node.icon" /> 两种用法都依赖全局组件）
  installWflowIcons(app);

  // 动态更新标题
  watchEffect(() => {
    if (preferences.app.dynamicTitle) {
      const routeTitle = router.currentRoute.value.meta?.title;
      const pageTitle =
        (routeTitle ? `${$t(routeTitle)} - ` : '') + preferences.app.name;
      useTitle(pageTitle);
    }
  });

  app.mount('#app');
}

export { bootstrap };
