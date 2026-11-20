package io.zz.iam.agreement.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import io.zz.iam.agreement.entity.AgreementSignRecord;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 用户协议签署记录Service
 */
public interface AgreementSignRecordService {

    IPage<SignRecordDTO> page(PageReq pageReq);

    List<SignRecordDTO> list(ListReq listReq);

    List<Map<String, Object>> stat(StatReq statReq);

    /**
     * 签署协议（幂等：同一账户对同一协议版本只记录一次）
     */
    SignDTO sign(SignReq signReq);

    /**
     * 当前账户待签署的强制协议（要求登录且已生效、按最新版本判断）
     */
    List<AgreementService.AgreementDTO> pending(PendingReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        // 同名等值(EQ)查询不加注解
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;
        Long agreementId;
        @CriteriaField(field = "agreementId", operator = Operator.IN)
        Set<Long> agreementIds;
        Long accountId;
        String accountName;
        String signFingerprint;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<AgreementSignRecord, ?>> orderByAsc;

        public QueryWrapper<AgreementSignRecord> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, AgreementSignRecord.class);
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
    class StatReq extends ListReq {
        @CriteriaField(ignore = true)
        SimpleStatHelper.StatReq stat;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SignReq {
        Long agreementId;
        /**
         * 应用编码：按应用校验协议适用范围；匿名签署时必填，还需用它解析租户
         */
        String appCode;
        String signIp;
        String signOs;
        String signVersion;
        String signFingerprint;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SignDTO {
        SignRecordDTO record;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class PendingReq {
        Long accountId;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class SignRecordDTO extends AgreementSignRecord {
    }
}
