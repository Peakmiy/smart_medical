package com.example.smart_medical_system;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@MapperScan("com.example.smart_medical_system.mapper")
@EnableScheduling
@SpringBootApplication
public class SmartMedicalSystemApplication {

    public static void main(String[] args) {
        SpringApplication.run(SmartMedicalSystemApplication.class, args);
    }

}
