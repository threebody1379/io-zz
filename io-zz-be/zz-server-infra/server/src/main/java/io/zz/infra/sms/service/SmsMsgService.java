package io.zz.infra.sms.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.infra.sms.entity.SmsMsg;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.utils.BitMask;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.List;
import java.util.Set;

public interface SmsMsgService {

    IPage<SmsMsgDTO> page(PageReq pageReq);

    List<SmsMsgDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        @CriteriaField
        Long id;
        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        @CriteriaField
        Long templateId;
        @CriteriaField
        String templateCode;
        @CriteriaField
        String mobile;
        @CriteriaField
        SmsMsg.Status status;
        @CriteriaField(field = "status", operator = Operator.IN)
        Set<SmsMsg.Status> statuses;
        @CriteriaField
        String bizType;
        @CriteriaField
        String bizNo;
        @CriteriaField
        Long batchId;

        /**
         * 是否组装关联的模板信息
         */
        @CriteriaField(ignore = true)
        Boolean needTemplate;

        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<SmsMsg, Long>> orderByAsc;

        public QueryWrapper<SmsMsg> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, SmsMsg.class);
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
        SmsMsg msg;

        Set<SmsMsg.Feature> enableFeatures;
        Set<SmsMsg.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        SmsMsgDTO msg;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class SmsMsgDTO extends SmsMsg {
        /**
         * 关联的短信模板，仅在 needTemplate = true 时返回
         */
        SmsTemplateService.SmsTemplateDTO template;

        public Set<SmsMsg.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(SmsMsg.Feature.values(), getFeature());
        }
    }
}
