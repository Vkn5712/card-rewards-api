package com.cardrewards.common;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class AppConfig {

    /**
     * Injected everywhere "now" is needed, so time-based rules can be tested with a fixed clock.
     * Ticks in microseconds, PostgreSQL's timestamp precision, so a value reads back exactly as it was written.
     */
    @Bean
    Clock clock() {
        return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));
    }

    @Bean
    OpenAPI cardRewardsOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Card Transaction & Rewards API")
                .version("0.1.0")
                .description("""
                        Authorize card transactions with fraud checks, view transaction history, \
                        reverse transactions, and earn or redeem reward points. \
                        A declined authorization is still a successful API call: it returns 201 \
                        with status DECLINED and a plain-language reason."""));
    }
}
