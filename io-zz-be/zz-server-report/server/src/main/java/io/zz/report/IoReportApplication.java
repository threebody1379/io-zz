package io.zz.report;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.service.registry.ImportHttpServices;

/**
 * 报表服务启动类：报表定义 + 润乾 SPL（esproc）数据集执行。
 */
@ImportHttpServices(basePackages = {"io.zz"})
@SpringBootApplication
public class IoReportApplication {

    static void main(String[] args) {
        SpringApplication.run(IoReportApplication.class, args);
    }
}
