package io.zz.flow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.service.registry.ImportHttpServices;

@ImportHttpServices(basePackages = {"io.zz"})
@SpringBootApplication
public class IoFlowApplication {

    static void main(String[] args) {
        SpringApplication.run(IoFlowApplication.class, args);
    }

}
