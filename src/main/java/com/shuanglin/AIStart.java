package com.shuanglin;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;

@SpringBootApplication
@ComponentScan(
    basePackages = {"com.shuanglin.ai", "com.shuanglin.common", "com.shuanglin.dao"},
    excludeFilters = @ComponentScan.Filter(
        type = FilterType.REGEX,
        pattern = "com.shuanglin.train.*"
    )
)
public class AIStart {
	public static void main(String[] args) {
		SpringApplication.run(AIStart.class, args);
	}
}
