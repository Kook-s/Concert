package io.concert.domain.repository;

import io.concert.domain.model.Queue;

import java.util.Optional;

public interface QueueRepository {

    Queue issueToken(Long userId, String token, long maxActiveTokens);

    void removeToken(String token);

    Long getActiveTokenCount();

    Long getWaitingTokenCount();

    Queue findToken(String token);

    Optional<Long> findActiveTokenUser(String token);

    void promoteWaitingTokens(long maxActiveTokens);
}
