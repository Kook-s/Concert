package io.concert.domain.component.event;

import io.concert.domain.component.port.MessageProducer;
import io.concert.domain.model.PaymentEvent;
import io.concert.domain.repository.OutboxRepository;
import io.concert.support.type.OutboxStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.concurrent.CompletableFuture;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentEventDispatcherTest {

    @Mock
    private MessageProducer messageProducer;

    @Mock
    private OutboxRepository outboxRepository;

    @InjectMocks
    private PaymentEventDispatcher dispatcher;

    @Test
    void 전송_성공시_Outbox를_SEND_SUCCESS로_변경한다() {
        PaymentEvent event = event("success-uuid");
        when(messageProducer.send(event)).thenReturn(CompletableFuture.completedFuture(null));

        dispatcher.dispatch(event);

        verify(outboxRepository).updateStatus("success-uuid", OutboxStatus.SEND_SUCCESS);
    }

    @Test
    void 전송_실패시_Outbox를_SEND_FAIL로_변경한다() {
        PaymentEvent event = event("fail-uuid");
        when(messageProducer.send(event)).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("kafka down")));

        dispatcher.dispatch(event);

        verify(outboxRepository).updateStatus("fail-uuid", OutboxStatus.SEND_FAIL);
    }

    private PaymentEvent event(String uuid) {
        return new PaymentEvent(
                1L,
                "concert-payment",
                "1",
                "{}",
                "COMPLETED",
                OutboxStatus.INIT.name(),
                java.time.LocalDateTime.now(),
                uuid
        );
    }
}
