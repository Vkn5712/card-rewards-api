package com.cardrewards.ratelimit;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * A token bucket kept in Redis, so the limit holds across every instance of the service.
 *
 * <p>Reading the bucket and taking from it happen in one Lua script, which Redis runs without interleaving
 * other commands. As separate GET and SET calls, two instances could both read "1 left" and both proceed.
 *
 * <p>When Redis is unreachable every request is allowed. The limiter protects against overload; refusing all
 * purchases because the limiter is down would cause the outage it is there to prevent.
 */
@Component
public class RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

    // Uses Redis's own clock, so instances with drifting clocks still agree. Returns 0, or the seconds to wait.
    private static final RedisScript<Long> TAKE_ONE = RedisScript.of("""
            local capacity, refill = tonumber(ARGV[1]), tonumber(ARGV[2])
            local time = redis.call('TIME')
            local now = tonumber(time[1]) + tonumber(time[2]) / 1000000
            local bucket = redis.call('HMGET', KEYS[1], 'tokens', 'at')
            local tokens = tonumber(bucket[1]) or capacity
            local at = tonumber(bucket[2]) or now
            tokens = math.min(capacity, tokens + math.max(0, now - at) * refill)
            local wait = 0
            if tokens >= 1 then tokens = tokens - 1 else wait = math.ceil((1 - tokens) / refill) end
            redis.call('HSET', KEYS[1], 'tokens', tostring(tokens), 'at', string.format('%.6f', now))
            redis.call('EXPIRE', KEYS[1], math.ceil(capacity / refill) + 1)
            return wait
            """, Long.class);

    private final StringRedisTemplate redis;

    public RateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Takes one request from the bucket. Returns 0 if allowed, otherwise how many seconds to wait. */
    public long take(String caller, RateLimitProperties.Bucket bucket) {
        try {
            Long wait = redis.execute(TAKE_ONE, List.of("rate:" + caller),
                    String.valueOf(bucket.capacity()), String.valueOf(bucket.refillPerSecond()));
            return wait == null ? 0 : wait;
        } catch (DataAccessException e) {
            log.warn("Rate limits are not being enforced: Redis is unavailable ({})", e.getMessage());
            return 0;
        }
    }
}
