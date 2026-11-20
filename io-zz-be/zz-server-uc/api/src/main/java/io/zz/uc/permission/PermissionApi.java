package io.zz.uc.permission;

import io.zz.support.common.cloud.PermissionClient;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

@HttpExchange("lb://uc-server/permission")
public interface PermissionApi {

    @PostExchange("/get")
    PermissionClient.PermissionVO getPermission(@RequestBody GetPermissionReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class GetPermissionReq {
        Long accountId;
    }

}
