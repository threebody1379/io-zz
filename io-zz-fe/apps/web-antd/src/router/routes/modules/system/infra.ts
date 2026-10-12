import type { RouteRecordRaw } from 'vue-router';

/**
 * 系统管理 > 基础设施模块静态路由（开发/测试临时入口）
 * @description 生产环境菜单由后端 /mine/resource 动态生成，本文件仅在本地开发阶段提供页面访问入口，
 * 后端资源表正式录入对应菜单后可删除（避免路径重复需移除）：
 * - /system/infra/oss/provider：系统管理 > 基础设施 > OSS > 供应商管理
 * - /system/infra/oss/bucket：系统管理 > 基础设施 > OSS > 桶管理（可独立访问，
 *   供应商列表「桶配置」以侧边栏嵌入该面板，query: providerId）
 * - /system/infra/oss/file：系统管理 > 基础设施 > OSS > 文件管理
 * - /system/infra/captcha/rule：系统管理 > 基础设施 > 验证码 > 规则管理
 * - /system/infra/captcha/record：系统管理 > 基础设施 > 验证码 > 记录管理
 * - /system/infra/mcs/rule：系统管理 > 基础设施 > 消息中心 > 推送规则管理
 * - /system/infra/mcs/msg：系统管理 > 基础设施 > 消息中心 > 消息记录管理
 * - /system/infra/config：系统管理 > 基础设施 > 服务配置（含配置项维护抽屉）
 */
const infraRoutes: RouteRecordRaw[] = [
  {
    component: () => import('#/views/system/infra/oss/provider/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:cloud',
      title: 'OSS 供应商管理',
    },
    name: 'SystemInfraOssProvider',
    path: '/system/infra/oss/provider',
  },
  {
    component: () => import('#/views/system/infra/oss/bucket/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:box',
      title: 'OSS 桶管理',
    },
    name: 'SystemInfraOssBucket',
    path: '/system/infra/oss/bucket',
  },
  {
    component: () => import('#/views/system/infra/oss/file/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:folder-open',
      title: 'OSS 文件管理',
    },
    name: 'SystemInfraOssFile',
    path: '/system/infra/oss/file',
  },
  {
    component: () => import('#/views/system/infra/email/provider/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:mail',
      title: '邮件供应商管理',
    },
    name: 'SystemInfraEmailProvider',
    path: '/system/infra/email/provider',
  },
  {
    component: () => import('#/views/system/infra/email/rule/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:mail-plus',
      title: '邮件规则管理',
    },
    name: 'SystemInfraEmailRule',
    path: '/system/infra/email/rule',
  },
  {
    component: () => import('#/views/system/infra/email/log/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:mail-open',
      title: '邮件日志管理',
    },
    name: 'SystemInfraEmailLog',
    path: '/system/infra/email/log',
  },
  {
    component: () => import('#/views/system/infra/sms/provider/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:message-square',
      title: '短信供应商管理',
    },
    name: 'SystemInfraSmsProvider',
    path: '/system/infra/sms/provider',
  },
  {
    component: () => import('#/views/system/infra/sms/template/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:message-square-text',
      title: '短信模板管理',
    },
    name: 'SystemInfraSmsTemplate',
    path: '/system/infra/sms/template',
  },
  {
    component: () => import('#/views/system/infra/sms/msg/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:message-circle',
      title: '短信记录管理',
    },
    name: 'SystemInfraSmsMsg',
    path: '/system/infra/sms/msg',
  },
  {
    component: () => import('#/views/system/infra/captcha/rule/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:shield-check',
      title: '验证码规则管理',
    },
    name: 'SystemInfraCaptchaRule',
    path: '/system/infra/captcha/rule',
  },
  {
    component: () => import('#/views/system/infra/captcha/record/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:shield',
      title: '验证码记录管理',
    },
    name: 'SystemInfraCaptchaRecord',
    path: '/system/infra/captcha/record',
  },
  {
    component: () => import('#/views/system/infra/region/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:map',
      title: '行政区划管理',
    },
    name: 'SystemInfraRegion',
    path: '/system/infra/region',
  },
  {
    component: () => import('#/views/system/infra/announce/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:megaphone',
      title: '公告管理',
    },
    name: 'SystemInfraAnnounce',
    path: '/system/infra/announce',
  },
  {
    component: () => import('#/views/system/infra/config/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:settings',
      title: '服务配置管理',
    },
    name: 'SystemInfraConfig',
    path: '/system/infra/config',
  },
  {
    component: () => import('#/views/system/infra/mcs/rule/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:bell-ring',
      title: '消息推送规则管理',
    },
    name: 'SystemInfraMcsRule',
    path: '/system/infra/mcs/rule',
  },
  {
    component: () => import('#/views/system/infra/mcs/msg/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:inbox',
      title: '消息记录管理',
    },
    name: 'SystemInfraMcsMsg',
    path: '/system/infra/mcs/msg',
  },
  {
    component: () => import('#/views/system/infra/mcs/msg-log/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:scroll-text',
      title: '推送记录详情',
    },
    name: 'SystemInfraMcsMsgLog',
    path: '/system/infra/mcs/msg-log',
  },
  {
    component: () => import('#/views/system/infra/job-log/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:terminal',
      title: '任务运行日志',
    },
    name: 'SystemInfraJobLog',
    path: '/system/infra/job-log',
  },
  {
    component: () => import('#/views/system/infra/dts-task/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:download',
      title: '下载中心',
    },
    name: 'SystemInfraDtsTask',
    path: '/system/infra/dts-task',
  },
  {
    component: () => import('#/views/system/infra/short-url/rule/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:link',
      title: '短链规则管理',
    },
    name: 'SystemInfraShortUrlRule',
    path: '/system/infra/short-url/rule',
  },
  {
    component: () => import('#/views/system/infra/short-url/url/index.vue'),
    meta: {
      hideInMenu: true,
      icon: 'lucide:unlink',
      title: '短链记录',
    },
    name: 'SystemInfraShortUrl',
    path: '/system/infra/short-url/url',
  },
];

export default infraRoutes;
