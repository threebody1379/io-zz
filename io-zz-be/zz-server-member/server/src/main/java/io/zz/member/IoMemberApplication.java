package io.zz.member;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.service.registry.ImportHttpServices;

/**
 * 会员中心（Member）业务服务启动类。
 * <p>
 * {@code @ImportHttpServices} 扫描 {@code @HttpExchange} 契约（如 iam 的 AccountApi），
 * 新增会员时可按需远程开通系统登录用户。
 */
@ImportHttpServices(basePackages = {"io.zz"})
@SpringBootApplication
public class IoMemberApplication {

    static void main(String[] args) {
        SpringApplication.run(IoMemberApplication.class, args);
    }

}
