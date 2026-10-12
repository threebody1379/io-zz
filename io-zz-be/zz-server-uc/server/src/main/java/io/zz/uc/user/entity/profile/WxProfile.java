package io.zz.uc.user.entity.profile;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WxProfile {
    /**
     * wxOpenId
     * key = appId, value = openId
     */
    private Map<String, String> wxOpenIds;

    /**
     * 身份证号
     */
    private String wxUnionId;
}
