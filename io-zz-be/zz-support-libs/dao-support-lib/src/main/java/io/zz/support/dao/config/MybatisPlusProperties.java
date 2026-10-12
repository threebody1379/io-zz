package io.zz.support.dao.config;

import com.baomidou.mybatisplus.annotation.DbType;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.concurrent.TimeUnit;

@Data
@ConfigurationProperties(prefix = "io.zz.support.dao")
public class MybatisPlusProperties {

    private DbType dbType = DbType.MYSQL;

    private QueryLimitProperties queryLimit = new QueryLimitProperties();
    private SlowQueryProperties slowQuery = new SlowQueryProperties();
    private EncryptProperties encrypt = new EncryptProperties();

    @Data
    public static class QueryLimitProperties {
        private Boolean enable = true;
        private Integer limit = 1021;
    }

    @Data
    public static class SlowQueryProperties {
        private Boolean enable = false;
        /**
         * 慢查询阈值，单位毫秒
         */
        private Long thresholdMillis = TimeUnit.SECONDS.toMillis(10);
    }

    /**
     * 敏感字段（{@code @EncryptField}）自动加解密配置
     */
    @Data
    public static class EncryptProperties {
        /**
         * 关闭后 {@code @EncryptField} 字段以明文落库，仅供本地排查问题
         */
        private Boolean enable = true;
        /**
         * Base64 编码的 AES 密钥，解码后长度必须为 16/24/32 字节（AES-128/192/256）
         */
        private String key;
    }
}
