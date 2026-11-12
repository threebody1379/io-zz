/**
 * 发号器模块：场景定义（seqno_scene）维护编码生成规则，流水（seqno_log）记录每次发号结果，供其它服务按场景取号。
 * <p>
 * 编码由 {@code io.zz.infra.seqno.codec} 的模板 + 段策略渲染；模板为空时走兼容模式。
 * 调用方可通过 GenerateReq.params 传入业务维度，批量取号后在客户端缓存。
 */
package io.zz.infra.seqno;
