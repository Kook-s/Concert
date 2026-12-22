package io.concert.domain.component.event;

import io.concert.domain.component.port.MessageProducer;
import io.concert.domain.model.PaymentEvent;
import io.concert.domain.repository.OutboxRepository;
import io.concert.support.type.OutboxStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentEventDispatcher {

    private final MessageProducer messageProducer;
    private final OutboxRepository outboxRepository;

    public void dispatch(PaymentEvent event) {
        try {
            messageProducer.send(event).whenComplete((ignored, throwable) -> {
                if (throwable == null) {
                    outboxRepository.updateStatus(event.getUuid(), OutboxStatus.SEND_SUCCESS);
                    log.info("Payment event sent. uuid={}, topic={}", event.getUuid(), event.getTopic());
                    return;
                }

                outboxRepository.updateStatus(event.getUuid(), OutboxStatus.SEND_FAIL);
                log.warn("Payment event send failed. uuid={}, topic={}", event.getUuid(), event.getTopic(), throwable);
            });
        } catch (Exception exception) {
            outboxRepository.updateStatus(event.getUuid(), OutboxStatus.SEND_FAIL);
            log.warn("Payment event dispatch failed before send. uuid={}", event.getUuid(), exception);
        }
    }
}
