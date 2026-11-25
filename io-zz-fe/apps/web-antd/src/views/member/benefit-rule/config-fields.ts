/**
 * 会员权益规则「config」字段的展示与表单元数据
 * @description 规则 config 的键/类型由后端 web-options 的 types[].ext.fields 反射生成，
 * 这里只负责中文标签与提示；未登记的字段回退显示字段名。
 */

/** 配置字段标签 */
export const BENEFIT_RULE_CONFIG_FIELD_LABELS: Record<string, string> = {
  serviceName: '服务名称',
  storeId: '可核销门店',
  remark: '配置备注',
};

/** 配置字段补充说明（表单下方展示） */
export const BENEFIT_RULE_CONFIG_FIELD_HINTS: Record<string, string> = {
  serviceName: '线下核销时展示的服务项目名称',
  storeId: '留空表示不限门店核销',
  remark: '选填，仅供规则维护参考',
};

/** 配置字段标签（带字段名兜底） */
export function configFieldLabel(name: string) {
  return BENEFIT_RULE_CONFIG_FIELD_LABELS[name] ?? name;
}

/** 需要按「门店」下拉渲染的配置字段 */
export const BENEFIT_RULE_STORE_FIELDS: string[] = ['storeId'];

/** 各权益类型下必填的配置字段（键为规则类型） */
export const BENEFIT_RULE_REQUIRED_CONFIG_FIELDS: Record<string, string[]> = {
  OFFLINE_SERVICE: ['serviceName'],
};

/** 需要按数字输入渲染的配置字段类型（后端返回值简单类名） */
export const BENEFIT_RULE_NUMBER_TYPES: string[] = ['Integer', 'Long', 'Short'];
