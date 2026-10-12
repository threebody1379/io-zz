package io.zz.infra.sms.provider.mock;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import io.zz.infra.sms.entity.SmsProvider;
import io.zz.infra.sms.provider.SenderProvider;
import io.zz.infra.sms.provider.SenderProvider.SendResp.SendRespItem;
import io.zz.support.common.json.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.RandomUtils;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Mock 短信供应商（联调用，默认模拟发送成功），对应 {@code SmsProvider.SmsProviderType.MOCK}，配置见 {@code SmsProvider.MockConfig}。
 * <p>
 * prototype 作用域：每个供应商配置（sms_provider 记录）都会从容器取一个独立实例，
 * 避免多个供应商共享同一份 init 配置。
 */
@Slf4j
@Scope(value = ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@Component
public class MockSenderProvider implements SenderProvider {

    private SmsProvider.MockConfig config;

    @Override
    public SendResp send(SendReq message) {
        log.info("[mock] send sms message: {}", JsonUtil.toJsonString(message));

        boolean simulateFail = config != null && config.getFailRate() != null && config.getFailRate() > 0
                && RandomUtils.nextInt(0, 100) < config.getFailRate();
        List<String> mobiles = message.getMobiles() == null ? List.of() : message.getMobiles();
        List<SendRespItem> items = mobiles.stream()
                .map(mobile -> SendRespItem.builder()
                        .mobile(mobile)
                        .success(!simulateFail)
                        .error(simulateFail ? "[mock] 模拟短信发送失败" : null)
                        .bizId(simulateFail ? null : IdWorker.getIdStr())
                        .build())
                .collect(Collectors.toList());
        return SendResp.builder()
                .success(!simulateFail)
                .error(simulateFail ? "[mock] 模拟短信发送失败" : null)
                .items(items)
                .build();
    }

    @Override
    public void init(Map<String, Object> providerConfig) {
        config = JsonUtil.convert(providerConfig, SmsProvider.MockConfig.class);
        log.info("[mock] init mock provider, config = {}", config);
    }
}
