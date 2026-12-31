/**
 * 报表模块对外出口
 * @description 其他页面嵌入报表统一从这里引入：
 * `<ReportViewer code="R..." />`，免登录分享场景另行传入 loader。
 */
export { default as ReportViewer } from './viewer/report-viewer.vue';
export { defaultReportLoader } from './viewer/types';
export type { ReportLoader, ReportRef } from './viewer/types';
