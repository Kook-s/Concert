package io.concert.domain.service;

import io.concert.domain.model.Queue;
import io.concert.domain.repository.QueueRepository;
import io.concert.support.code.ErrorType;
import io.concert.support.exception.CoreException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Objects;

@Service
@RequiredArgsConstructor
public class QueueService {

    private final QueueRepository queueRepository;
    private static final long MAX_ACTIVE_TOKENS =200;

    public Queue issueToken(Long userId) {
        return queueRepository.issueToken(userId, Queue.createTokenValue(userId), MAX_ACTIVE_TOKENS);
    }

    public void expireToken(String token) {
        queueRepository.removeToken(token);
    }

    public void validateToken(String token) {
        if (queueRepository.findActiveTokenUser(token).isEmpty()) {
            throw new CoreException(ErrorType.TOKEN_INVALID, "유효하지 않은 토큰입니다.");
        }
    }

    public void validateTokenOwner(String token, Long userId) {
        Long tokenUserId = queueRepository.findActiveTokenUser(token)
                .orElseThrow(() -> new CoreException(ErrorType.TOKEN_INVALID, "유효하지 않은 토큰입니다."));
        if (!Objects.equals(tokenUserId, userId)) {
            throw new CoreException(ErrorType.TOKEN_INVALID, "토큰 사용자와 요청 사용자가 일치하지 않습니다.");
        }
    }

    public Queue getToken(String token, Long userId) {
        Queue queue = queueRepository.findToken(token);
        if (!Objects.equals(queue.userId(), userId)) {
            throw new CoreException(ErrorType.TOKEN_INVALID, "토큰 사용자와 요청 사용자가 일치하지 않습니다.");
        }
        return queue;
    }

    public void updateActiveTokens() {
        queueRepository.promoteWaitingTokens(MAX_ACTIVE_TOKENS);
    }
}
