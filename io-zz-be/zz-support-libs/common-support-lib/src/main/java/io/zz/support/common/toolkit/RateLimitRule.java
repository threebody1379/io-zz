package io.zz.support.common.toolkit;

import io.zz.support.common.exception.Zssert;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.temporal.ChronoUnit;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public
class RateLimitRule {
    Integer permit;
    Integer interval;
    ChronoUnit timeUnit;

    void check() {
        Zssert.checkNonNull(permit, "令牌数不能为空");
        Zssert.checkNonNull(interval, "窗口时长不能为空");
        Zssert.checkNonNull(timeUnit, "时间单位不能为空");
    }
}
