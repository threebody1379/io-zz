package io.zz.infra.shorturl;

import io.zz.support.common.web.WebOperator;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.time.LocalDateTime;

@HttpExchange("lb://infra-server/short-url")
public interface ShortUrlApi {

    @PostExchange("/get")
    GetResp get(@RequestBody GetReq req);

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class GetReq {
        @NotBlank(message = "规则不能为空")
        String ruleCode;
        @NotBlank(message = "路径不能为空")
        String path;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class GetResp {
        String shortUrl;
        LocalDateTime closeTime;
    }
}
