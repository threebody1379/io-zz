package io.zz.infra.sms.api;

import io.zz.support.common.web.WebOperator;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.List;
import java.util.Map;

@HttpExchange("lb://infra-server/sms")
public interface SmsApi {

    /**
     * 异步发送：入队后由事件触发发送，接口立即返回（适合不感知结果的场景）
     */
    @PostExchange("/async-send")
    void asyncSend(@RequestBody SendReq req);

    /**
     * 同步发送：入队并等待发送完成返回（适合验证码/二维码等需感知结果的场景）
     */
    @PostExchange("/sync-send")
    void syncSend(@RequestBody SendReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SendReq {
        @NotEmpty(message = "短信模板编码不能为空")
        private String code;
        @NotEmpty(message = "mobiles 不能为空")
        @Size(max = 100, min = 1, message = "每次仅支持100个手机号")
        List<String> mobiles;

        private Map<String, Object> params;

        /**
         * 业务类型
         */
        private String bizType;
        /**
         * 业务自定义key, 用于限流等
         */
        private String bizNo;

        private WebOperator operator;
    }

}
