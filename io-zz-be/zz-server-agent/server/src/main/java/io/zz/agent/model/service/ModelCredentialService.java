package io.zz.agent.model.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.agent.model.entity.ModelVendor;
import io.zz.agent.model.entity.ModelCredential;
import io.zz.agent.model.service.ModelVendorService;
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

import java.util.List;
import java.util.Set;

/**
 * 大模型凭证。
 * <p>
 * 请求/返回模型定义在 Service 接口内部，Controller 只定义 HTTP 请求体并通过 toReq() 转换。
 */
public interface ModelCredentialService {

    IPage<ModelCredentialDTO> page(PageReq pageReq);

    List<ModelCredentialDTO> list(ListReq listReq);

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
        String name;

        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;

        /**
         * 按关联厂商的接入协议筛选（凭证本身已无该字段，走厂商子查询）
         */
        @CriteriaField(ignore = true)
        ModelVendor.ProtocolType protocolType;

        EnableEnum status;

        @CriteriaField(ignore = true)
        Boolean needPlain;

        /**
         * 是否装配模型列表
         */
        @CriteriaField(ignore = true)
        Boolean needModels;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<ModelCredential, ?>> orderByAsc;

        public QueryWrapper<ModelCredential> toQueryWrapper() {
            QueryWrapper<ModelCredential> wrapper = QueryWrapperHelper.fromBean(this, ModelCredential.class);
            if (protocolType != null) {
                wrapper.apply("vendor_id IN (SELECT id FROM model_vendor WHERE protocol_type = {0})", protocolType.name());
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
        ModelCredential credential;
        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        ModelCredentialDTO credential;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class ModelCredentialDTO extends ModelCredential {
        /**
         * 凭证模型（needModels = true 时装配）
         */
        List<ModelService.ModelDTO> models;

        /**
         * 关联厂商信息（vendorId 对应的 ModelVendor，assemble 阶段批量装配）
         */
        ModelVendorService.VendorDTO vendor;
    }

    /**
     * 查询厂商侧当前可用的模型列表（OpenAI 兼容 / Anthropic 协议）。
     */
    List<RemoteModel> remoteModels(RemoteModelsReq remoteModelsReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RemoteModelsReq {
        /**
         * 凭证ID
         */
        Long credentialId;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class RemoteModel {
        /**
         * 模型编码
         */
        String code;
        /**
         * 模型名称（厂商未提供时同 code）
         */
        String name;
    }
}
