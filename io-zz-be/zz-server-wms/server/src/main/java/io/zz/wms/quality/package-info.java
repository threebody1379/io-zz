/**
 * 质检域：任务 CRUD 与判定动作。不合格由 core 生成冻结单，复检合格由 core 写解冻流水，
 * 本包只维护质检流程与 freezeId 追溯，不持有冻结数量真值。
 */
package io.zz.wms.quality;
