package io.zz.sns;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.service.registry.ImportHttpServices;

/**
 * SNS 业务服务启动类。
 * <p>
 * 当前仅提供服务骨架，业务模型与接口后续按 docs/vibe 规范补充。
 */
@ImportHttpServices(basePackages = {"io.zz"})
@SpringBootApplication
public class IoSnsApplication {

    public static void main(String[] args) {
        SpringApplication.run(IoSnsApplication.class, args);
    }

}
