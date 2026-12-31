package io.zz.flow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.service.registry.ImportHttpServices;

/**
 * {@code @EnableScheduling} 是 {@code @JobWatcher}（流程运行时补偿任务）生效的前提。
 */
@EnableScheduling
@ImportHttpServices(basePackages = {"io.zz"})
@SpringBootApplication
public class IoFlowApplication {

    static void main(String[] args) {
        SpringApplication.run(IoFlowApplication.class, args);
    }

}
