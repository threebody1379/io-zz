package io.zz.support.common.cloud;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Set;

public interface PermissionClient {

    PermissionVO getPermission(Long accountId);


    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class PermissionVO {
        public static PermissionVO EMPTY = PermissionVO.builder().roles(Set.of()).resources(Set.of()).build();

        Set<String> roles;

        Set<String> resources;
    }
}
