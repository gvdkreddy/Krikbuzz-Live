package com.krikbuzz.simulator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * Distributed expiring leader lock with fencing tokens implemented in Redis.
 * If the active leader dies, the lease expires and the standby instance acquires
 * leadership with a strictly higher fencing token.
 */
@Component
@Profile("redis")
public class RedisLeadershipLock implements LeadershipLock {
    private static final Logger log = LoggerFactory.getLogger(RedisLeadershipLock.class);

    private static final String ACQUIRE_OR_RENEW_LUA = """
            local lockKey = KEYS[1]
            local fenceKey = KEYS[2]
            local owner = ARGV[1]
            local ttlMs = tonumber(ARGV[2])

            local current = redis.call('GET', lockKey)
            if not current then
                local token = redis.call('INCR', fenceKey)
                redis.call('SET', lockKey, owner .. ':' .. token, 'PX', ttlMs)
                return {1, token}
            end
            local prefix = owner .. ':'
            if string.sub(current, 1, string.len(prefix)) == prefix then
                redis.call('PEXPIRE', lockKey, ttlMs)
                local token = tonumber(string.sub(current, string.len(prefix) + 1)) or 0
                return {1, token}
            end
            return {0, 0}
            """;

    private static final String RELEASE_LUA = """
            local lockKey = KEYS[1]
            local owner = ARGV[1]
            local current = redis.call('GET', lockKey)
            if current and string.sub(current, 1, string.len(owner) + 1) == owner .. ':' then
                return redis.call('DEL', lockKey)
            end
            return 0
            """;

    private final StringRedisTemplate redisTemplate;
    private final String ownerId = UUID.randomUUID().toString();
    private final DefaultRedisScript<List> acquireScript;
    private final DefaultRedisScript<Long> releaseScript;

    public RedisLeadershipLock(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.acquireScript = new DefaultRedisScript<>();
        this.acquireScript.setScriptText(ACQUIRE_OR_RENEW_LUA);
        this.acquireScript.setResultType(List.class);

        this.releaseScript = new DefaultRedisScript<>();
        this.releaseScript.setScriptText(RELEASE_LUA);
        this.releaseScript.setResultType(Long.class);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Lease acquireOrRenew(String name, Duration ttl) {
        try {
            String lockKey = "krikbuzz:leader:" + name;
            String fenceKey = "krikbuzz:leader-fence:" + name;
            List<Long> res = redisTemplate.execute(
                    acquireScript,
                    List.of(lockKey, fenceKey),
                    ownerId,
                    String.valueOf(Math.max(1000L, ttl.toMillis()))
            );
            if (res == null || res.size() < 2) {
                return Lease.follower();
            }
            return new Lease(res.get(0) == 1L, res.get(1));
        } catch (Exception ex) {
            log.warn("Redis leader lock check failed for {}: {}", name, ex.getMessage());
            return Lease.follower();
        }
    }

    @Override
    public void release(String name) {
        try {
            redisTemplate.execute(releaseScript, List.of("krikbuzz:leader:" + name), ownerId);
        } catch (Exception ex) {
            log.debug("Failed releasing Redis leader lock {}: {}", name, ex.getMessage());
        }
    }
}
