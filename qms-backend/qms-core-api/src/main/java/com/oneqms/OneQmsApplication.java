package com.oneqms;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.modulith.Modulithic;
import org.springframework.scheduling.annotation.EnableScheduling;

@Modulithic(systemName = "oneQMS")
@SpringBootApplication
@EnableScheduling
public class OneQmsApplication {

    public static void main(String[] args) {
        SpringApplication.run(OneQmsApplication.class, args);
    }
}
