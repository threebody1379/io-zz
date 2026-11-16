package io.zz.ticket;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.service.registry.ImportHttpServices;

/**
 * 工单（Ticket）业务服务启动类。
 * <p>
 * {@code @ImportHttpServices} 扫描 {@code @HttpExchange} 契约（如其它模块暴露的远程接口），
 * 工单模块当前暂无对外跨服务契约，保留以兼容后续扩展。
 */
@ImportHttpServices(basePackages = {"io.zz"})
@SpringBootApplication
public class IoTicketApplication {

    static void main(String[] args) {
        SpringApplication.run(IoTicketApplication.class, args);
    }
}
