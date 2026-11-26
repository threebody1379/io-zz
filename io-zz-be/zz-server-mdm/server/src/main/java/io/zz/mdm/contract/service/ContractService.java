package io.zz.mdm.contract.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.mdm.contract.domain.Contract;
import io.zz.mdm.contract.domain.Contract.ContractNature;
import io.zz.mdm.contract.domain.Contract.ContractType;
import io.zz.mdm.contract.domain.Contract.PartyBType;
import io.zz.mdm.foundation.entity.Attachment;
import io.zz.mdm.foundation.entity.Log;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import org.apache.commons.lang3.StringUtils;

import java.util.List;
import java.util.Set;

/**
 * 合同主档：page / list / detail / upsert；status 启停，不物理删除。
 * 甲方为公司类型组织，乙方为供应商或客户；附件在 upsert 中全量维护。
 */
public interface ContractService {

    IPage<ContractDTO> page(PageReq pageReq);

    List<ContractDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        String code;

        @CriteriaField(field = "code", operator = Operator.LIKE)
        String codeLike;

        ContractType contractType;

        ContractNature contractNature;

        Long partyAOrgId;

        PartyBType partyBType;

        Long partyBId;

        EnableEnum status;

        /** 关键字：同时匹配 code / name（OR） */
        @CriteriaField(ignore = true)
        String keyword;

        /** 是否装配附件 */
        @CriteriaField(ignore = true)
        Boolean needAttachments;

        /** 是否装配变更日志（倒序，最多 10000 条） */
        @CriteriaField(ignore = true)
        Boolean needLogs;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<Contract, Long>> orderByAsc;

        public QueryWrapper<Contract> toQueryWrapper() {
            QueryWrapper<Contract> wrapper = QueryWrapperHelper.fromBean(this, Contract.class);
            if (StringUtils.isNotBlank(keyword)) {
                String kw = keyword.trim();
                wrapper.lambda().and(w -> w.like(Contract::getCode, kw)
                        .or().like(Contract::getName, kw));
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
        Contract contract;
        /** 附件：null 表示不修改，空列表表示清空，传入列表表示全量覆盖 */
        List<Attachment> attachments;
        /** 需要显式置空的实体属性名（如 signDate / amount） */
        List<String> updateNullFields;
        /** 由 Controller 从登录上下文注入 */
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        /** 保存后的合同：附件仅在本次请求涉及时装配，其余为 null（需要全量请调 /contract/detail） */
        ContractDTO contract;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ContractDTO extends Contract {
        /** 甲方组织编码（按 partyAOrgId 装配） */
        private String partyACode;
        /** 甲方组织名称（按 partyAOrgId 装配） */
        private String partyAName;
        /** 乙方编码（按 partyBType + partyBId 装配） */
        private String partyBCode;
        /** 乙方名称（按 partyBType + partyBId 装配） */
        private String partyBName;
        /** 附件（needAttachments 为 true 时装配） */
        private List<Attachment> attachments;
        /** 变更日志：needLogs 为 true 时装配（倒序） */
        private List<Log> logs;
    }
}
