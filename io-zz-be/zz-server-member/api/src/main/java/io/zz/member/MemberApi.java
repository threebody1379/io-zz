package io.zz.member;

import io.zz.support.common.enums.EnableEnum;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.List;

/**
 * 会员中心对外契约。
 * <p>
 * 供 ECS 下单 / 结算时查询收货地址、校验权益规则编码，以及订单履约时远程发放权益。
 * 按项目约定只声明调用方关心的字段，其余字段序列化时忽略；不暴露会员侧 entity / service 模型。
 */
@HttpExchange("lb://member-server")
public interface MemberApi {

    /** 查询会员收货地址（ECS 只取当前会员名下指定地址做快照） */
    @PostExchange("/address/list")
    List<AddressVO> listAddresses(@RequestBody AddressListReq req);

    /** 查询权益规则（ECS 校验 SKU 交付编码、解析线下服务规则） */
    @PostExchange("/benefit/rule/list")
    List<BenefitRuleVO> listBenefitRules(@RequestBody BenefitRuleListReq req);

    /** 发放权益（内部服务调用，member 侧固定以系统操作人落库） */
    @PostExchange("/benefit/internal/ship")
    ShipResp ship(@RequestBody ShipReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class AddressListReq {
        private Long id;
        private Long memberId;
        private EnableEnum status;
        private Integer limitSize;
    }

    @Data
    class AddressVO {
        private Long id;
        private String receiverName;
        private String receiverPhone;
        private String province;
        private String provinceCode;
        private String city;
        private String cityCode;
        private String district;
        private String districtCode;
        private String town;
        private String townCode;
        private String detail;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class BenefitRuleListReq {
        private String code;
        private String name;
        /** {@code MemberBenefitRule.Type} 的枚举名 */
        private String type;
        private EnableEnum status;
        private Integer limitSize;
    }

    @Data
    class BenefitRuleVO {
        private Long id;
        private String code;
        private String name;
        /** {@code MemberBenefitRule.Type} 的枚举名 */
        private String type;
        private EnableEnum status;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ShipReq {
        /** 接收权益的会员ID */
        private Long memberId;
        /** 权益规则ID */
        private Long ruleId;
        /** {@code MemberBenefit.Source} 的枚举名，如 AUTO */
        private String source;
        /** 来源单号（发放幂等键） */
        private String sourceNo;
        private String summary;
        private String remark;
    }

    @Data
    class ShipResp {
        private Boolean success;
        /** 发放出的权益实例编码（核销码） */
        private String benefitCode;
        private String msg;
    }
}
