/**
 * wflow 流程设计器图标
 * @description 设计器模板里有两类图标用法：
 * - 标签写法：<Close /> / <ArrowRight />（需要组件已注册）
 * - 字符串写法：<component :is="node.icon" />，icon 来自 ProcessNodes 的 'Stamp' / 'Share' 等
 * 因此统一在应用启动时注册为全局组件，避免逐处改造模板
 */
import type { App, Component } from 'vue';

import {
  ArrowLeft,
  ArrowRight,
  BottomRight,
  Clock,
  Close,
  CopyDocument,
  Delete,
  Edit,
  Minus,
  OfficeBuilding,
  Operation,
  Plus,
  Promotion,
  Search,
  Share,
  Stamp,
  TopLeft,
  WarningFilled,
} from '@element-plus/icons-vue';

/** 设计器用到的图标集合（key 即模板里引用的组件名） */
export const WFLOW_ICONS: Record<string, Component> = {
  ArrowLeft,
  ArrowRight,
  BottomRight,
  Clock,
  Close,
  CopyDocument,
  Delete,
  Edit,
  Minus,
  OfficeBuilding,
  Operation,
  Plus,
  Promotion,
  Search,
  Share,
  Stamp,
  TopLeft,
  WarningFilled,
};

/** 注册设计器图标（幂等，重复调用只会覆盖同名组件） */
export function installWflowIcons(app: App): void {
  for (const [name, icon] of Object.entries(WFLOW_ICONS)) {
    app.component(name, icon);
  }
}
