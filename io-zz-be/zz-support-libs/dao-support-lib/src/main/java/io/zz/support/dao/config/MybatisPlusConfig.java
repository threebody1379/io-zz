package io.zz.support.dao.config;

import com.baomidou.mybatisplus.autoconfigure.ConfigurationCustomizer;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import io.zz.support.common.context.AppRuntime;
import io.zz.support.common.enums.AppEnvEnum;
import io.zz.support.dao.mybatisplus.plugins.LimitInterceptor;
import io.zz.support.dao.mybatisplus.plugins.SlowQueryInterceptor;
import io.zz.support.dao.mybatisplus.plugins.encrypt.AESEncryptor;
import io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptInterceptor;
import io.zz.support.dao.mybatisplus.plugins.encrypt.IEncryptor;
import io.zz.support.dao.mybatisplus.plugins.encrypt.NoOpEncryptor;
import io.zz.support.dao.mybatisplus.plugins.org.OrgDataIsolationInterceptor;
import io.zz.support.dao.mybatisplus.plugins.tenant.TenantHandler;
import io.zz.support.dao.mybatisplus.plugins.tenant.TenantInterceptor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.ibatis.logging.stdout.StdOutImpl;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@Slf4j
@EnableTransactionManagement
@AutoConfiguration
@EnableConfigurationProperties(MybatisPlusProperties.class)
@RequiredArgsConstructor
public class MybatisPlusConfig {

    private final MybatisPlusProperties mybatisPlusProperties;

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();

        TenantInterceptor tenantLineInnerInterceptor = new TenantInterceptor();
        tenantLineInnerInterceptor.setTenantLineHandler(new TenantHandler());
        interceptor.addInnerInterceptor(tenantLineInnerInterceptor);

        // 组织数据权限(org_id 行级隔离): 需位于分页插件之前, 保证分页 count SQL 一并携带过滤条件
        interceptor.addInnerInterceptor(new OrgDataIsolationInterceptor());

        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(mybatisPlusProperties.getDbType()));
        return interceptor;
    }

    /**
     * 敏感字段加解密器。
     * <p>
     * 开启加密（默认）后，标注 {@link io.zz.support.dao.mybatisplus.plugins.encrypt.EncryptField} 的字段
     * 写库前加密、查询返回时解密；未开启时返回 {@link NoOpEncryptor}，明进明出。
     */
    @Bean
    public IEncryptor encryptor() {
        if (!Boolean.TRUE.equals(mybatisPlusProperties.getEncrypt().getEnable())) {
            log.warn("敏感字段加密未开启, @EncryptField 字段将以明文落库, 仅限本地排查使用");
            return new NoOpEncryptor();
        }
        return new AESEncryptor(mybatisPlusProperties.getEncrypt().getKey());
    }

    @Bean
    public ConfigurationCustomizer configurationCustomizer(AppRuntime appRuntime, IEncryptor encryptor) {
        return configuration -> {

            // 最先注册：拿到最原始的参数，避免被其它插件改写后漏加密或重复加密
            configuration.addInterceptor(new EncryptInterceptor(encryptor));

            if (BooleanUtils.isTrue(mybatisPlusProperties.getQueryLimit().getEnable())) {
                LimitInterceptor limitInterceptor = LimitInterceptor.builder()
                        .overflowConsumer(limitContext -> {
                            log.error("数据库击穿告警, sql = {}, limitSize = {}", limitContext.getSql(), limitContext.getLimitSize());

                        })
                        .limitSize(mybatisPlusProperties.getQueryLimit().getLimit())
                        .build();
                configuration.addInterceptor(limitInterceptor);
            }

            if (BooleanUtils.isTrue(mybatisPlusProperties.getSlowQuery().getEnable())) {
                SlowQueryInterceptor slowQueryInterceptor = SlowQueryInterceptor.builder()
                        .threshold(mybatisPlusProperties.getSlowQuery().getThresholdMillis())
                        .slowQueryConsumer(slowQueryContext -> {
                            log.error("数据库慢查询告警, content = {}", slowQueryContext);
                        })
                        .build();
                configuration.addInterceptor(slowQueryInterceptor);
            }

            if (appRuntime.getEnv() == AppEnvEnum.local) {
                configuration.setLogImpl(StdOutImpl.class);
            }
        };
    }
}
