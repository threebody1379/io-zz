package io.zz.ecs.member.account.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.member.account.entity.MemberAccountFreeze;
import io.zz.ecs.member.account.entity.MemberAccountTrans;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 账户冻结记录：查询走标准分页/列表/统计；写入只开放给账户处理器（create / updateStatus）。
 */
public interface MemberAccountFreezeService {

    IPage<MemberAccountFreezeDTO> page(PageReq pageReq);

    List<MemberAccountFreezeDTO> list(ListReq listReq);

    /**
     * 聚合统计：条件与列表一致，另带 SimpleStatHelper.StatReq 描述统计项/分组
     */
    List<Map<String, Object>> stat(StatReq statReq);

    /**
     * 查询账户下某业务单的冻结中记录，不存在返回 null。
     */
    MemberAccountFreeze getFreezing(Long accountId, String bizType, String bizNo);

    /**
     * 创建冻结记录（仅冻结处理器调用）。
     */
    MemberAccountFreezeDTO create(CreateReq req);

    /**
     * 更新冻结状态（仅取消冻结/扣减处理器调用）。
     */
    void updateStatus(Long id, MemberAccountFreeze.Status status, WebOperator operator);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        Long memberId;
        Long accountId;
        String freezeNo;
        String bizNo;
        String bizType;
        MemberAccountFreeze.Status status;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<MemberAccountFreeze, Long>> orderByAsc;

        public QueryWrapper<MemberAccountFreeze> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, MemberAccountFreeze.class);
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

    /**
     * 统计条件继承 ListReq（统计条件与列表条件一致），只多一个统计描述
     */
    @Data
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class CreateReq {
        Long accountId;
        Long memberId;
        String freezeNo;
        String transNo;
        String bizType;
        String bizNo;
        java.math.BigDecimal amount;
        String summary;
        String remark;
        WebOperator operator;
    }

    @Data
    @SuperBuilder
    // XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class MemberAccountFreezeDTO extends MemberAccountFreeze {
    }
}
