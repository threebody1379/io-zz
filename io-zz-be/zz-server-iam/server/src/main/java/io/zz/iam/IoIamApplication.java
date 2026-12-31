package io.zz.iam;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.service.registry.ImportHttpServices;

@ImportHttpServices(basePackages = {"io.zz"})
@SpringBootApplication
public class IoIamApplication {

    static void main(String[] args) {
        SpringApplication.run(IoIamApplication.class, args);
    }

}
