package io.zz.ecs.pay.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.ecs.pay.channel.PayChannelProcessor;
import io.zz.ecs.pay.entity.PayChannel;
import io.zz.support.common.enums.EnableEnum;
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

import java.util.List;
import java.util.Set;

/**
 * 支付渠道配置：请求/返回模型一律定义在 Service 接口内部，Controller 只定义自己的 HTTP 请求体并 toReq() 转换。
 */
public interface PayChannelService {

    IPage<PayChannelDTO> page(PageReq pageReq);

    List<PayChannelDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    /**
     * 按渠道编码取渠道配置与预初始化的适配器，调用方无需再自行维护 type → processor 映射。
     * <p>
     * <b>不校验启用状态</b>：渠道回调与在途单据处理（查单 / 关单 / 撤销 / 退款）必须在渠道被禁用后仍然可用，
     * 否则禁用渠道会导致历史单据无法收尾；下单 / 退款等新发起的入口需自行校验 {@code channel.getStatus()}。
     * <p>
     * 渠道不存在或该类型尚未接入适配器时直接抛业务异常。
     */
    PayChannelVO getProcessorByCode(String code);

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
        String code;
        // 按渠道编码批量取（支付单列表回填 channel 时使用）
        @CriteriaField(field = "code", operator = Operator.IN)
        Set<String> codes;
        // 模糊查询用独立属性 + 映射真实列名，不要在 name 上叠加 LIKE
        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;
        PayChannel.Type type;
        PayChannel.Scene scene;
        /** 绑定的收银终端号（等值查询） */
        String terminalNo;
        EnableEnum status;

        // 非数据库字段必须 ignore，否则会被拼进 SQL
        @CriteriaField(ignore = true)
        Integer limitSize;
        @CriteriaField(ignore = true)
        List<SFunction<PayChannel, Long>> orderByAsc;

        public QueryWrapper<PayChannel> toQueryWrapper() {
            return QueryWrapperHelper.fromBean(this, PayChannel.class);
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
        PayChannel channel;

        Set<PayChannel.Feature> enableFeatures;
        Set<PayChannel.Feature> disableFeatures;

        String scene;
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        PayChannelDTO channel;
    }

    @Data
    @SuperBuilder
    //XXX 一定要写 @NoArgsConstructor，避免反序列化失败
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class PayChannelDTO extends PayChannel {
        public Set<PayChannel.Feature> getFeatures() {
            return BitMask.getEnabledBitMasks(PayChannel.Feature.values(), getFeature());
        }
    }

    /**
     * 渠道配置 + 适配器：一次查询即可拿到配置与对应处理器，避免调用方各自维护分发映射。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class PayChannelVO {
        /** 渠道配置（不校验启用状态，新支付入口请自行校验 status） */
        private PayChannelDTO channel;
        /** 启动时预初始化好的渠道适配器 */
        private PayChannelProcessor processor;
    }
}
