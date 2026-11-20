package io.zz.infra.mcs.api;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.Map;

@HttpExchange("lb://infra-server/mcs-msg")
public interface McsMsgApi {

    @PostExchange("/send")
    void send(@RequestBody SendReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SendReq {
        String ruleCode;
        Long accountId;
        Map<String, Object> params;
        String bizType;
        String bizNo;
    }
}
