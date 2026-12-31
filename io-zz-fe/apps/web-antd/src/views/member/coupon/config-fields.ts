import type { CouponConfigField, CouponTemplateType } from '#/api/member';

/**
 * 优惠券 config 字段中文名（键为 `类型.字段名`，文案与后端配置类注释对齐）
 * 新增配置项时同步补充，用于模板表单/详情与券快照详情展示。
 */
export const COUPON_CONFIG_FIELD_LABELS: Record<string, string> = {
  'DISCOUNT.maxDiscountAmount': '最高优惠金额（元）',
  'DISCOUNT.minOrderAmount': '最低订单金额（元）',
  'DISCOUNT.rate': '折扣率（如 0.85）',
  'FIXED_AMOUNT.amount': '抵扣金额（元）',
  'FIXED_AMOUNT.minOrderAmount': '最低订单金额（元）',
};

/**
 * 配置字段补充说明（键同 COUPON_CONFIG_FIELD_LABELS）
 * 表单标签列宽度有限，取值提示放在输入框下方展示。
 */
export const COUPON_CONFIG_FIELD_HINTS: Record<string, string> = {
  'DISCOUNT.maxDiscountAmount': '0 或留空表示不限',
  'DISCOUNT.minOrderAmount': '0 或留空表示不限',
  'DISCOUNT.rate': '大于 0 且小于 1，如 0.85 表示 8.5 折',
  'FIXED_AMOUNT.minOrderAmount': '0 或留空表示不限',
};

/**
 * 各券类型完整配置字段（兜底用）
 * @description 正常由 web-options types[].ext.fields 反射下发；字典不可用时代替渲染，
 * 避免模板表单因字段元数据缺失而提交空 config。
 */
export const COUPON_CONFIG_FIELDS_BY_TYPE: Record<
  CouponTemplateType,
  CouponConfigField[]
> = {
  DISCOUNT: [
    { name: 'rate', type: 'BigDecimal' },
    { name: 'minOrderAmount', type: 'BigDecimal' },
    { name: 'maxDiscountAmount', type: 'BigDecimal' },
  ],
  FIXED_AMOUNT: [
    { name: 'amount', type: 'BigDecimal' },
    { name: 'minOrderAmount', type: 'BigDecimal' },
  ],
};

/** 各券类型必填的配置字段（与后端 checkConfig 校验一致） */
export const COUPON_REQUIRED_CONFIG_FIELDS: Record<
  CouponTemplateType,
  string[]
> = {
  DISCOUNT: ['rate'],
  FIXED_AMOUNT: ['amount'],
};

/** 配置字段中文标签（未登记时回退为字段名 + 类型） */
export function couponConfigFieldLabel(
  type: CouponTemplateType | undefined,
  field: CouponConfigField,
) {
  return (
    COUPON_CONFIG_FIELD_LABELS[`${type}.${field.name}`] ??
    `${field.name}（${field.type}）`
  );
}
