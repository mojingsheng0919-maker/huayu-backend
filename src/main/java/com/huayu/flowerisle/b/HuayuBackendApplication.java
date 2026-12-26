package com.huayu.flowerisle.b;

import org.apache.ibatis.annotations.Mapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;

/**
 * 花屿模块化单体启动入口。
 *
 * <p>扫描范围包含整个 com.huayu.flowerisle，以便 A/C 在各自分支增加 Bean；当前分支只提供 B 的 Bean
 * 和 B 所声明的端口。A/C 的 Mapper 使用 {@code @Mapper} 注解即可被扫描。
 */
@SpringBootApplication(scanBasePackages = "com.huayu.flowerisle")
@MapperScan(basePackages = "com.huayu.flowerisle", annotationClass = Mapper.class)
@ConfigurationPropertiesScan("com.huayu.flowerisle")
@EnableMethodSecurity
@EnableScheduling
public class HuayuBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(HuayuBackendApplication.class, args);
    }
}

