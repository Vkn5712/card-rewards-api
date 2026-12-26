package com.cardrewards;

import org.springframework.boot.SpringApplication;

/**
 * Runs only this API, against throwaway PostgreSQL and Redis containers, and prints tokens to call it with:
 * {@code ./mvnw -pl card-api spring-boot:test-run}
 */
public class TestCardRewardsApplication {

    public static void main(String[] args) {
        SpringApplication.from(CardRewardsApplication::main)
                .with(TestcontainersConfiguration.class)
                .run(args);
        System.out.printf("%nasha (cardholder):   %s%n%npriya (card ops):    %s%n%npayment-gateway:     %s%n%n",
                TestTokens.cardholder("asha"), TestTokens.cardOps(), TestTokens.gateway());
    }
}
