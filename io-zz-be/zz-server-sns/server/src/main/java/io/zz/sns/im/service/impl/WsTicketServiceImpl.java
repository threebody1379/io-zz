package io.zz.sns.im.service.impl;

import io.zz.sns.im.service.WsTicketService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.web.context.ZzAccount;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WsTicketServiceImpl implements WsTicketService {

    private static final String KEY_PREFIX = "sns:im:ws:ticket:";
    private static final Duration TTL = Duration.ofSeconds(60);

    private final RedissonClient redissonClient;

    @Override
    public String issue(ZzAccount account) {
        Zssert.notNull(account, ResultCode.INVALID_PARAMS, "账号不能为空");
        String ticket = UUID.randomUUID().toString().replace("-", "");
        RBucket<String> bucket = redissonClient.getBucket(KEY_PREFIX + ticket);
        bucket.set(JsonUtil.toJsonString(account), TTL);
        return ticket;
    }

    @Override
    public ZzAccount consume(String ticket) {
        if (StringUtils.isBlank(ticket)) {
            return null;
        }
        RBucket<String> bucket = redissonClient.getBucket(KEY_PREFIX + ticket);
        // getAndSet(null) 保证票据一次性消费，重放握手会拿不到账号
        String json = bucket.getAndSet(null);
        return json == null ? null : JsonUtil.toObject(json, ZzAccount.class);
    }
}
