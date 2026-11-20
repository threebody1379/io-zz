package io.zz.ecs;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.service.registry.ImportHttpServices;

/**
 * 电商（ECS）业务服务启动类。
 * <p>
 * {@code @ImportHttpServices} 扫描 {@code @HttpExchange} 契约（如 iam 的 AccountApi），
 * 新增会员时按需远程开通系统登录用户。
 * <p>
 * {@code @EnableScheduling} 是 {@code @JobWatcher}（支付单轮询等任务）生效的前提。
 */
@EnableScheduling
@ImportHttpServices(basePackages = {"io.zz"})
@SpringBootApplication
public class IoEcsApplication {

    static void main(String[] args) {
        SpringApplication.run(IoEcsApplication.class, args);
    }
}
