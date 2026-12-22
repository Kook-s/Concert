package io.concert.domain.service;

import io.concert.domain.model.Queue;
import io.concert.domain.repository.QueueRepository;
import io.concert.support.code.ErrorType;
import io.concert.support.exception.CoreException;
import io.concert.support.type.QueueStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QueueServiceTest {

    private static final Long USER_ID = 1L;
    private static final String TOKEN = "test-token";

    @Mock
    private QueueRepository queueRepository;

    @InjectMocks
    private QueueService queueService;

    @Test
    void 토큰_발급을_원자적_저장소에_위임한다() {
        Queue expected = Queue.builder()
                .userId(USER_ID)
                .token(TOKEN)
                .status(QueueStatus.ACTIVE)
                .rank(0L)
                .build();
        when(queueRepository.issueToken(org.mockito.ArgumentMatchers.eq(USER_ID), anyString(), org.mockito.ArgumentMatchers.eq(200L)))
                .thenReturn(expected);

        Queue result = queueService.issueToken(USER_ID);

        ArgumentCaptor<String> tokenCaptor = ArgumentCaptor.forClass(String.class);
        verify(queueRepository).issueToken(org.mockito.ArgumentMatchers.eq(USER_ID), tokenCaptor.capture(), org.mockito.ArgumentMatchers.eq(200L));
        assertThat(tokenCaptor.getValue()).isNotBlank();
        assertThat(result).isEqualTo(expected);
    }

    @Test
    void 토큰을_삭제한다() {
        queueService.expireToken(TOKEN);
        verify(queueRepository).removeToken(TOKEN);
    }

    @Test
    void 활성_토큰이면_검증에_통과한다() {
        when(queueRepository.findActiveTokenUser(TOKEN)).thenReturn(Optional.of(USER_ID));
        queueService.validateToken(TOKEN);
        verify(queueRepository).findActiveTokenUser(TOKEN);
    }

    @Test
    void 활성_토큰이_아니면_검증에_실패한다() {
        when(queueRepository.findActiveTokenUser(TOKEN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> queueService.validateToken(TOKEN))
                .isInstanceOf(CoreException.class)
                .hasMessageContaining(ErrorType.TOKEN_INVALID.getMessage());
    }

    @Test
    void 토큰_소유자와_요청_사용자가_다르면_거절한다() {
        when(queueRepository.findActiveTokenUser(TOKEN)).thenReturn(Optional.of(USER_ID));

        assertThatThrownBy(() -> queueService.validateTokenOwner(TOKEN, 2L))
                .isInstanceOf(CoreException.class)
                .hasMessageContaining(ErrorType.TOKEN_INVALID.getMessage());
    }

    @Test
    void 대기열_상태도_토큰_소유자가_일치할_때만_반환한다() {
        Queue waiting = Queue.builder()
                .userId(USER_ID)
                .token(TOKEN)
                .status(QueueStatus.WAITING)
                .rank(1L)
                .build();
        when(queueRepository.findToken(TOKEN)).thenReturn(waiting);

        assertThat(queueService.getToken(TOKEN, USER_ID)).isEqualTo(waiting);
        assertThatThrownBy(() -> queueService.getToken(TOKEN, 2L))
                .isInstanceOf(CoreException.class);
    }

    @Test
    void 대기열_승격을_원자적_저장소에_위임한다() {
        queueService.updateActiveTokens();
        verify(queueRepository).promoteWaitingTokens(200L);
    }
}
