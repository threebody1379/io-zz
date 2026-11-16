package io.zz.ticket;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.service.registry.ImportHttpServices;

/**
 * 工单（Ticket）业务服务启动类。
 * <p>
 * {@code @ImportHttpServices} 扫描 {@code @HttpExchange} 契约（flow 流程/工作组、infra 消息中心）。
 * {@code @EnableScheduling} 驱动 {@code @JobWatcher}（SLA 定时扫描）。
 */
@ImportHttpServices(basePackages = {"io.zz"})
@EnableScheduling
@SpringBootApplication
public class IoTicketApplication {

    static void main(String[] args) {
        SpringApplication.run(IoTicketApplication.class, args);
    }
}
