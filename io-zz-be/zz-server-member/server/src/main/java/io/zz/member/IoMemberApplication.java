package io.zz.member;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.service.registry.ImportHttpServices;

/**
 * 会员中心（Member）业务服务启动类。
 * <p>
 * {@code @ImportHttpServices} 只扫描外部服务契约（iam 的 AccountApi），新增会员时远程开通系统登录用户；
 * 本服务对外的 {@code MemberApi} 由调用方扫描，避免在本地注册自调用客户端。
 */
@ImportHttpServices(basePackages = {"io.zz.iam"})
@SpringBootApplication
public class IoMemberApplication {

    static void main(String[] args) {
        SpringApplication.run(IoMemberApplication.class, args);
    }

}
