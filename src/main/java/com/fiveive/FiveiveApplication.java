package com.fiveive;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan("com.fiveive.vlm.config")
public class FiveiveApplication {

    public static void main(String[] args) {
        SpringApplication.run(FiveiveApplication.class, args);
    }
}
