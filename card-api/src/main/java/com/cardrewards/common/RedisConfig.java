package com.cardrewards.common;

import com.cardrewards.spending.SpendingProperties;
import com.cardrewards.spending.SpendingSummary;
import io.lettuce.core.ClientOptions;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.LoggingCacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;

/** Redis is an optimisation here, never a dependency: every use of it carries on when Redis is down. */
@Configuration(proxyBeanMethods = false)
@EnableCaching
public class RedisConfig implements CachingConfigurer {

    /** A failed cache read counts as a miss and a failed write is skipped. Both are logged. */
    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler();
    }

    /** While disconnected, fail at once. By default commands queue up and each request waits for the timeout. */
    @Bean
    LettuceClientOptionsBuilderCustomizer failFastWhenDisconnected() {
        return options -> options.disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS);
    }

    /** Stored as JSON of one known type, so a cache entry can never choose which class gets created. */
    @Bean
    RedisCacheManagerBuilderCustomizer spendingCache(SpendingProperties properties) {
        return caches -> caches.withCacheConfiguration("spending", RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(properties.cacheTtl())
                .disableCachingNullValues()
                .serializeValuesWith(SerializationPair.fromSerializer(
                        new JacksonJsonRedisSerializer<>(SpendingSummary.class))));
    }
}
