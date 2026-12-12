package com.cardrewards;

import org.springframework.boot.SpringApplication;

/**
 * Runs the app locally against a Testcontainers PostgreSQL, with no database to install:
 * {@code ./mvnw spring-boot:test-run}
 */
public class TestCardRewardsApplication {

    public static void main(String[] args) {
        SpringApplication.from(CardRewardsApplication::main)
                .with(TestcontainersConfiguration.class)
                .run(args);
    }
}
