package io.zz.infra.mcs.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.mcs.entity.McsMsg;
import io.zz.infra.mcs.entity.McsMsgLog;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import org.apache.commons.lang3.BooleanUtils;

import java.util.List;
import java.util.Set;

/**
 * 消息记录：发送（新增）与查询。
 * <p>
 * 发送 = 新增一条发给某用户的消息，通过 {@link #upsert(UpsertReq)} 完成（与 SmsMsgService 同构）：
 * <ol>
 *     <li>有 {@code msg.mcsRuleId}：校验规则存在且启用，title/content 为空时用规则的模板 + params
 *     经 {@code StringSubstitutor}（${key} 占位）渲染；</li>
 *     <li>无 {@code mcsRuleId}（非规则直发）：title/content 必须由调用方提供（仅站内信）。</li>
 * </ol>
 * 消息落库后发 MCS_MSG_UPSERTED 事件：由 SendMcsMsgHandler 消费，按规则启用的渠道逐个落推送日志并调用
 * McsSenderProvider 投递（INBOX 直接投递等待用户已读确认、SMS 走短信模块异步发送），日志状态
 * PENDING → PUSHED / CONFIRMED / FAILED。批量群发 = 上层循环调用 upsert（每用户一条）。
 * <p>
 * 接口只暴露 page / list / detail / upsert（详见 AGENTS.md）。
 * <p>
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface McsMsgService {

    IPage<McsMsgDTO> page(PageReq pageReq);

    List<McsMsgDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        // 属性名 ids ≠ 列名 id，必须显式映射；集合默认 IN
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        Long mcsRuleId;
        Long accountId;
        String bizType;
        String bizNo;
        // 模糊查询用独立属性 + 映射真实列名
        @CriteriaField(field = "title", operator = Operator.LIKE)
        String titleLike;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        /**
         * 仅我可见：收件人为当前登录账户（C 端收件箱）。为 true 时忽略 accountId 等值过滤。
         */
        @CriteriaField(ignore = true)
        Boolean onlyMine;
        /**
         * 返回每条消息的全渠道推送日志（管理端查看推送明细）
         */
        @CriteriaField(ignore = true)
        Boolean needLogs;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<McsMsg, Long>> orderByAsc;
        /**
         * 当前登录用户，仅 onlyMine 模式需要
         */
        @CriteriaField(ignore = true)
        WebOperator operator;

        public QueryWrapper<McsMsg> toQueryWrapper() {
            QueryWrapper<McsMsg> wrapper = QueryWrapperHelper.fromBean(this, McsMsg.class);
            if (BooleanUtils.isTrue(onlyMine)) {
                WebOperator op = this.operator;
                Zssert.checkNonNull(op, "操作人不能为空");
                Long accountId = op.getOperatorId();
                Zssert.checkNonNull(accountId, "未登录用户无法获取消息");
                wrapper.eq("account_id", accountId);
            }
            return wrapper;
        }
    }

    @Data
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;
        @CriteriaField(ignore = true)
        Integer pageSize;
        @CriteriaField(ignore = true)
        List<String> sort;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        /**
         * 消息本体：accountId 必填；mcsRuleId 非空时按规则渲染标题/内容并落渠道日志，
         * 否则 title/content 需由调用方提供（仅站内信）
         */
        McsMsg msg;

        Set<McsMsg.Feature> enableFeatures;
        Set<McsMsg.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        McsMsgDTO msg;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class McsMsgDTO extends McsMsg {
        /**
         * 全渠道推送日志：仅 needLogs = true 时组装（管理端查看渠道推送状态）
         */
        private List<McsMsgLog> logs;

        public Set<McsMsg.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(McsMsg.Feature.values(), getFeature());
        }
    }
}
