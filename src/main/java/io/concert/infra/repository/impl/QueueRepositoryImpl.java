package io.concert.infra.repository.impl;

import io.concert.domain.model.Queue;
import io.concert.domain.repository.QueueRepository;
import io.concert.support.code.ErrorType;
import io.concert.support.exception.CoreException;
import io.concert.support.type.QueueStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class QueueRepositoryImpl implements QueueRepository {

    private static final String ACTIVE_TOKEN_INDEX = "activeTokenIndex";
    private static final String WAITING_TOKEN_KEY = "waitingToken";
    private static final String ACTIVE_TOKEN_PREFIX = "activeToken:";
    private static final String WAITING_OWNER_PREFIX = "waitingTokenUser:";
    private static final Duration TOKEN_TTL = Duration.ofMinutes(10);

    private static final DefaultRedisScript<List> ISSUE_TOKEN_SCRIPT = new DefaultRedisScript<>("""
            local expired = redis.call('ZRANGEBYSCORE', KEYS[1], '-inf', ARGV[3])
            for _, token in ipairs(expired) do
                redis.call('DEL', ARGV[6] .. token)
            end
            redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', ARGV[3])

            local activeCount = redis.call('ZCARD', KEYS[1])
            local waitingCount = redis.call('ZCARD', KEYS[2])
            if activeCount < tonumber(ARGV[5]) and waitingCount == 0 then
                redis.call('ZADD', KEYS[1], ARGV[4], ARGV[1])
                redis.call('SET', ARGV[6] .. ARGV[1], ARGV[2], 'PX', ARGV[8])
                return {1, 0}
            end

            redis.call('ZADD', KEYS[2], ARGV[3], ARGV[1])
            redis.call('SET', ARGV[7] .. ARGV[1], ARGV[2])
            local rank = redis.call('ZRANK', KEYS[2], ARGV[1])
            return {0, rank + 1}
            """, List.class);

    private static final DefaultRedisScript<Long> ACTIVE_COUNT_SCRIPT = new DefaultRedisScript<>("""
            local expired = redis.call('ZRANGEBYSCORE', KEYS[1], '-inf', ARGV[1])
            for _, token in ipairs(expired) do
                redis.call('DEL', ARGV[2] .. token)
            end
            redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', ARGV[1])
            return redis.call('ZCARD', KEYS[1])
            """, Long.class);

    private static final DefaultRedisScript<Long> PROMOTE_SCRIPT = new DefaultRedisScript<>("""
            local expired = redis.call('ZRANGEBYSCORE', KEYS[1], '-inf', ARGV[1])
            for _, token in ipairs(expired) do
                redis.call('DEL', ARGV[5] .. token)
            end
            redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', ARGV[1])

            local capacity = tonumber(ARGV[3]) - redis.call('ZCARD', KEYS[1])
            if capacity <= 0 then
                return 0
            end

            local tokens = redis.call('ZRANGE', KEYS[2], 0, capacity - 1)
            local promoted = 0
            for _, token in ipairs(tokens) do
                local ownerKey = ARGV[6] .. token
                local owner = redis.call('GET', ownerKey)
                redis.call('ZREM', KEYS[2], token)
                redis.call('DEL', ownerKey)
                if owner then
                    redis.call('ZADD', KEYS[1], ARGV[2], token)
                    redis.call('SET', ARGV[5] .. token, owner, 'PX', ARGV[4])
                    promoted = promoted + 1
                end
            end
            return promoted
            """, Long.class);

    private static final DefaultRedisScript<Long> REMOVE_TOKEN_SCRIPT = new DefaultRedisScript<>("""
            redis.call('ZREM', KEYS[1], ARGV[1])
            redis.call('ZREM', KEYS[2], ARGV[1])
            redis.call('DEL', ARGV[2] .. ARGV[1])
            redis.call('DEL', ARGV[3] .. ARGV[1])
            return 1
            """, Long.class);

    private final StringRedisTemplate redisTemplate;

    @Override
    public Queue issueToken(Long userId, String token, long maxActiveTokens) {
        long now = System.currentTimeMillis();
        long expiresAt = now + TOKEN_TTL.toMillis();
        List<?> result = redisTemplate.execute(
                ISSUE_TOKEN_SCRIPT,
                List.of(ACTIVE_TOKEN_INDEX, WAITING_TOKEN_KEY),
                token,
                userId.toString(),
                Long.toString(now),
                Long.toString(expiresAt),
                Long.toString(maxActiveTokens),
                ACTIVE_TOKEN_PREFIX,
                WAITING_OWNER_PREFIX,
                Long.toString(TOKEN_TTL.toMillis())
        );

        if (result == null || result.size() != 2) {
            throw new CoreException(ErrorType.INTERNAL_ERROR, "대기열 토큰 발급 결과가 올바르지 않습니다.");
        }

        boolean active = ((Number) result.get(0)).longValue() == 1L;
        long rank = ((Number) result.get(1)).longValue();
        return Queue.builder()
                .userId(userId)
                .token(token)
                .status(active ? QueueStatus.ACTIVE : QueueStatus.WAITING)
                .expiredAt(active ? LocalDateTime.now().plus(TOKEN_TTL) : null)
                .rank(active ? 0L : rank)
                .build();
    }

    @Override
    public void removeToken(String token) {
        redisTemplate.execute(
                REMOVE_TOKEN_SCRIPT,
                List.of(ACTIVE_TOKEN_INDEX, WAITING_TOKEN_KEY),
                token,
                ACTIVE_TOKEN_PREFIX,
                WAITING_OWNER_PREFIX
        );
    }

    @Override
    public Long getActiveTokenCount() {
        Long count = redisTemplate.execute(
                ACTIVE_COUNT_SCRIPT,
                List.of(ACTIVE_TOKEN_INDEX),
                Long.toString(System.currentTimeMillis()),
                ACTIVE_TOKEN_PREFIX
        );
        return count == null ? 0L : count;
    }

    @Override
    public Long getWaitingTokenCount() {
        Long count = redisTemplate.opsForZSet().zCard(WAITING_TOKEN_KEY);
        return count == null ? 0L : count;
    }

    @Override
    public Queue findToken(String token) {
        Optional<Long> activeUser = findActiveTokenUser(token);
        if (activeUser.isPresent()) {
            return Queue.builder()
                    .userId(activeUser.get())
                    .token(token)
                    .status(QueueStatus.ACTIVE)
                    .rank(0L)
                    .build();
        }

        Long rank = redisTemplate.opsForZSet().rank(WAITING_TOKEN_KEY, token);
        String waitingUser = redisTemplate.opsForValue().get(WAITING_OWNER_PREFIX + token);
        if (rank != null && waitingUser != null) {
            return Queue.builder()
                    .userId(Long.valueOf(waitingUser))
                    .token(token)
                    .rank(rank + 1)
                    .status(QueueStatus.WAITING)
                    .build();
        }

        throw new CoreException(ErrorType.RESOURCE_NOT_FOUND, "토큰: " + token);
    }

    @Override
    public Optional<Long> findActiveTokenUser(String token) {
        String userId = redisTemplate.opsForValue().get(ACTIVE_TOKEN_PREFIX + token);
        return userId == null ? Optional.empty() : Optional.of(Long.valueOf(userId));
    }

    @Override
    public void promoteWaitingTokens(long maxActiveTokens) {
        long now = System.currentTimeMillis();
        redisTemplate.execute(
                PROMOTE_SCRIPT,
                List.of(ACTIVE_TOKEN_INDEX, WAITING_TOKEN_KEY),
                Long.toString(now),
                Long.toString(now + TOKEN_TTL.toMillis()),
                Long.toString(maxActiveTokens),
                Long.toString(TOKEN_TTL.toMillis()),
                ACTIVE_TOKEN_PREFIX,
                WAITING_OWNER_PREFIX
        );
    }
}
