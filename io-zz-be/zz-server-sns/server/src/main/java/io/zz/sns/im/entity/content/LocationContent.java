package io.zz.sns.im.entity.content;

import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 位置消息内容 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LocationContent implements IMessageContent {

    private Double lat;
    private Double lng;
    private String address;

    @Override
    public void check() {
        Zssert.isTrue(lat != null && lat >= -90 && lat <= 90,
                ResultCode.INVALID_PARAMS, "位置消息的纬度不合法");
        Zssert.isTrue(lng != null && lng >= -180 && lng <= 180,
                ResultCode.INVALID_PARAMS, "位置消息的经度不合法");
    }
}
