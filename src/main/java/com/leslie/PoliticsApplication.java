package com.leslie;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
@MapperScan({"com.leslie.modules.chat.mapper", "com.leslie.modules.material.mapper", "com.leslie.modules.knowledgebase.mapper"})
public class PoliticsApplication {

    public static void main(String[] args) {
        SpringApplication.run(PoliticsApplication.class, args);
    }

}
