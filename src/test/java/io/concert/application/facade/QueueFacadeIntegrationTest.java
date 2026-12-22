package io.concert.application.facade;

import io.concert.IntegrationTestSupport;
import io.concert.domain.model.Queue;
import io.concert.domain.service.QueueService;
import io.concert.infra.entity.UserEntity;
import io.concert.infra.repository.jpa.UserJpaRepository;
import io.concert.support.code.ErrorType;
import io.concert.support.exception.CoreException;
import io.concert.support.type.QueueStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
public class QueueFacadeIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private QueueFacade queueFacade;

    @Autowired
    private UserJpaRepository userJpaRepository;

    @Autowired
    private QueueService queueService;

    private final Long USER_ID = 1L;

    @Test
    @Transactional
    void 토큰을_생성한다() {
        // given
        Long userId = USER_ID;

        // when
        Queue token = queueFacade.issueToken(userId);

        // then
        assertThat(token).isNotNull();
        assertThat(token.userId()).isEqualTo(userId);
        assertThat(token.status()).isEqualTo(QueueStatus.ACTIVE);
    }

    @Test
    @Transactional
    void 토큰이_활성_상태인_사용자가_200명인_경우_이후_요청자는_대기_상태의_토큰을_받는다() {
        // given
        for (long userId = 11; userId <= 201; userId++) {
            userJpaRepository.save(UserEntity.builder().id(userId).username("queue-user-" + userId).build());
        }
        List<Queue> tokenList = new ArrayList<>();
        int activeCnt = 0;
        int waitingCnt = 0;

        // when
        // 200명의 대기자를 대기열에 추가
        for(long l = 1; l <= 201; l++) {
            Queue dummyToken = queueFacade.issueToken( l);
            tokenList.add(dummyToken);
        }

        // then
        for (Queue queue : tokenList) {
            QueueStatus status = queue.status();
            if (status.equals(QueueStatus.ACTIVE)) {
                activeCnt++;
            } else if (status.equals(QueueStatus.WAITING)){
                waitingCnt++;
            }
        }

        // ACTIVE 토큰이 200개인지 검증
        assertThat(activeCnt + waitingCnt).isEqualTo(201);

        // WAITING 토큰이 1개인지 검증한다.
        assertThat(waitingCnt).isOne();
    }

    @Test
    void 활성_토큰이_비면_대기_토큰을_원자적으로_승격하고_소유자를_유지한다() {
        for (long userId = 11; userId <= 201; userId++) {
            userJpaRepository.save(UserEntity.builder().id(userId).username("promote-user-" + userId).build());
        }

        List<Queue> tokens = new ArrayList<>();
        for (long userId = 1; userId <= 201; userId++) {
            tokens.add(queueFacade.issueToken(userId));
        }
        Queue waiting = tokens.get(200);
        assertThat(waiting.status()).isEqualTo(QueueStatus.WAITING);

        queueService.expireToken(tokens.get(0).token());
        queueService.updateActiveTokens();

        Queue promoted = queueFacade.status(waiting.token(), waiting.userId());
        assertThat(promoted.status()).isEqualTo(QueueStatus.ACTIVE);
        assertThat(promoted.userId()).isEqualTo(waiting.userId());
    }

    @Test
    void 활성_토큰은_발급_사용자만_조회할_수_있다() {
        Queue token = queueFacade.issueToken(USER_ID);

        assertThat(queueFacade.status(token.token(), USER_ID).userId()).isEqualTo(USER_ID);
        assertThatThrownBy(() -> queueFacade.status(token.token(), 2L))
                .isInstanceOf(CoreException.class)
                .hasMessageContaining(ErrorType.TOKEN_INVALID.getMessage());
    }
}
