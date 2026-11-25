import type { MemberPointRuleType } from '#/api/member';

/**
 * 积分规则配置字段中文名（键为 `类型.字段名`，文案与后端配置类注释对齐）
 * 新增配置项时同步补充，用于表单标签与详情展示。
 */
export const POINT_RULE_CONFIG_FIELD_LABELS: Record<string, string> = {
  'CONSUMPTION.spendAmount': '每消费金额（元）',
  'CONSUMPTION.earnPoints': '每消费可获得积分',
  'CONSUMPTION.maxPointsPerTrans': '单笔最多积分',
  'CHECKIN.pointsPerCheckin': '每次签到积分',
  'CHECKIN.cycleDays': '循环周期（天）',
  'CHECKIN.cycleBonusPoints': '签满周期额外奖励积分',
  'DEDUCT.pointsPerAmount': '每抵扣 1 元所需积分',
  'DEDUCT.maxDeductAmount': '单笔最多抵扣金额',
};

/**
 * 配置字段补充说明（键同 POINT_RULE_CONFIG_FIELD_LABELS）
 * @description 表单标签列宽度有限，取值提示放在输入框下方展示，避免标签被截断。
 */
export const POINT_RULE_CONFIG_FIELD_HINTS: Record<string, string> = {
  'CONSUMPTION.maxPointsPerTrans': '0 或留空表示不限制',
  'CHECKIN.cycleDays': '0 或留空表示不循环',
  'DEDUCT.maxDeductAmount': '留空表示不限制',
};

/** 各规则类型必填的配置字段（与后端校验一致） */
export const POINT_RULE_REQUIRED_CONFIG_FIELDS: Record<MemberPointRuleType, string[]> = {
  CONSUMPTION: ['spendAmount', 'earnPoints'],
  CHECKIN: ['pointsPerCheckin'],
  DEDUCT: ['pointsPerAmount'],
};
