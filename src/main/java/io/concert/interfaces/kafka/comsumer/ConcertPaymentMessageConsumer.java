package io.concert.interfaces.kafka.comsumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.concert.domain.dto.PaymentEventCommand;
import io.concert.infra.entity.ProcessedPaymentEventEntity;
import io.concert.infra.repository.jpa.ProcessedPaymentEventJpaRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

@Slf4j
@Component
@RequiredArgsConstructor
public class ConcertPaymentMessageConsumer {

    private final ObjectMapper objectMapper;
    private final ProcessedPaymentEventJpaRepository processedEventRepository;

    @Transactional
    @KafkaListener(topics = "concert-payment", groupId = "concert-group")
    public void consume(ConsumerRecord<String, String> record, Acknowledgment acknowledgment) {
        try {
            String payload = record.value();
            PaymentEventCommand event = objectMapper.readValue(payload, PaymentEventCommand.class);
            if (processedEventRepository.existsByEventUuid(event.uuid())) {
                log.info("Skip duplicated payment event. uuid={}", event.uuid());
                acknowledgment.acknowledge();
                return;
            }

            String paymentType = new String(
                    record.headers().lastHeader("payment-type").value(),
                    StandardCharsets.UTF_8
            );

            log.info("Received message: type={}, payload={}", paymentType, payload);

            if("COMPLETED".equals(paymentType)) {
                // ture
            } else if("CANCELLED".equals(paymentType)) {
                // false
            }
            processedEventRepository.save(ProcessedPaymentEventEntity.from(event.uuid()));
            acknowledgment.acknowledge();
        } catch (Exception e) {
            log.error("Error while processing Kafka message", e);
            throw new IllegalStateException("Payment event processing failed", e);
        }
    }

}
