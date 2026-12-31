package io.zz.mdm;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.service.registry.ImportHttpServices;

@SpringBootApplication
@ImportHttpServices(basePackages = {"io.zz"})
public class IoMdmApplication {

    static void main(String[] args) {
        SpringApplication.run(IoMdmApplication.class, args);
    }

}
