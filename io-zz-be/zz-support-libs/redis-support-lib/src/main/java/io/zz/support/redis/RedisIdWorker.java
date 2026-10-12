package io.zz.support.redis;

import io.zz.support.common.context.AppRuntime;
import lombok.Builder;
import org.apache.commons.lang3.StringUtils;
import org.redisson.api.RedissonClient;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * https://blog.csdn.net/m0_54189068/article/details/131546812
 */
public class RedisIdWorker {

    private static final long BEGIN_TIMESTAMP = 1640995200L;
    private static final long COUNT_BITS = 32;
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private RedissonClient redissonClient;
    private AppRuntime appRuntime;

    @Builder
    public RedisIdWorker(RedissonClient redissonClient, AppRuntime appRuntime) {
        this.redissonClient = redissonClient;
        this.appRuntime = appRuntime;
    }

    /**
     * 根据时间+redis产生当天自增id
     */
    public long getDailyNextId(String prefix, LocalDate date) {
        String key = appRuntime.buildPrefixKey("support", "icr",prefix,  DATE_FORMATTER.format(date));
        return redissonClient.getAtomicLong(key).incrementAndGet();
    }

    /**
     * 返回 prefix+yyyyMMddHHmmss+递增id
     *
     * @param prefix
     * @param padSize
     * @return
     */
    public String getDailyNo(String prefix, int padSize) {
        LocalDateTime now = LocalDateTime.now();
        long dailyNextId = getDailyNextId(prefix, now.toLocalDate());
        return prefix + DATE_TIME_FORMATTER.format(now) + StringUtils.leftPad(String.valueOf(dailyNextId), padSize, "0");
    }
}
