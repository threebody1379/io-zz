package io.zz.infra.mcs.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import io.zz.infra.mcs.entity.McsMsgLog;
import io.zz.infra.mcs.entity.McsRule;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;
import org.apache.commons.lang3.BooleanUtils;

import java.util.List;
import java.util.Set;

/**
 * 消息推送日志：一条消息 × 一种渠道一行，记录该渠道的推送/确认状态。
 * <p>
 * 只读为主（C 端"我的消息"/"未读消息"在此按 accountId + pushType + status 查询）；
 * 写操作仅收敛到 {@link #upsert(UpsertReq)} 的<b>状态修改</b>：只接收 id + status，
 * 当改为 {@code CONFIRMED}（渠道确认已读/回执）时同时写入 confirmTime。
 * 与其它实体不同，本模块 upsert 不发事件：日志状态流转属轻量写，无下游消费。
 * <p>
 * 接口只暴露 page / list / detail / upsert（详见 AGENTS.md）。
 * "我的消息"用 ListReq 的 onlyMine（收件人为当前用户），"未读"用 onlyUnviewed
 * （INBOX 渠道非 CONFIRMED），两者组合即"查看我未读的"，参考 {@code AnnounceService} 的
 * onlyMine / onlyUnviewed 构建方式。
 * <p>
 * 请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface McsMsgLogService {

    IPage<McsMsgLogDTO> page(PageReq pageReq);

    List<McsMsgLogDTO> list(ListReq listReq);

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
        Long mcsMsgId;
        Long mcsRuleId;
        Long accountId;
        McsRule.PushType pushType;
        McsMsgLog.Status status;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        /**
         * 仅我可见：收件人为当前登录账户。为 true 时忽略 accountId 等值过滤。
         */
        @CriteriaField(ignore = true)
        Boolean onlyMine;
        /**
         * 仅我可见模式下，排除已确认（已读/已回执）的消息：INBOX 渠道且状态非 CONFIRMED。
         */
        @CriteriaField(ignore = true)
        Boolean onlyUnviewed;

        @CriteriaField(ignore = true)
        Integer limitSize;
        /**
         * 当前登录用户，仅 onlyMine 模式需要
         */
        @CriteriaField(ignore = true)
        WebOperator operator;

        public QueryWrapper<McsMsgLog> toQueryWrapper() {
            QueryWrapper<McsMsgLog> wrapper = QueryWrapperHelper.fromBean(this, McsMsgLog.class);
            if (BooleanUtils.isTrue(onlyMine)) {
                WebOperator op = this.operator;
                Zssert.checkNonNull(op, "操作人不能为空");
                Long currentAccountId = op.getOperatorId();
                Zssert.checkNonNull(currentAccountId, "未登录用户无法获取消息");
                wrapper.eq("account_id", currentAccountId);
                if (BooleanUtils.isTrue(onlyUnviewed)) {
                    wrapper.ne("status", McsMsgLog.Status.CONFIRMED.name());
                }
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
         * 日志本体：仅允许修改状态，只接收 id + status。
         */
        McsMsgLog log;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        McsMsgLogDTO log;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class McsMsgLogDTO extends McsMsgLog {
    }
}