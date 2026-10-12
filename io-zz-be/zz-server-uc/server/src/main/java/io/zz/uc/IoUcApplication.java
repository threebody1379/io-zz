package io.zz.uc;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.service.registry.ImportHttpServices;

@ImportHttpServices(basePackages = {"io.zz"})
@SpringBootApplication
public class IoUcApplication {

    static void main(String[] args) {
        SpringApplication.run(IoUcApplication.class, args);
    }

}
