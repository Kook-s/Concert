package io.concert.interfaces.kafka.comsumer;

import io.concert.IntegrationTestSupport;
import io.concert.infra.repository.jpa.ProcessedPaymentEventJpaRepository;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.support.Acknowledgment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@SpringBootTest
class ConcertPaymentMessageConsumerIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private ConcertPaymentMessageConsumer consumer;

    @Autowired
    private ProcessedPaymentEventJpaRepository processedEventRepository;

    @Test
    void 같은_uuid의_결제_이벤트를_두_번_수신해도_한_번만_처리한다() {
        String payload = """
                {"id":1,"reservationId":1,"userId":1,"amount":10000,
                 "paymentAt":"2026-08-18 10:00:00.000","uuid":"duplicate-event-uuid"}
                """;
        ConsumerRecord<String, String> record = new ConsumerRecord<>(
                "concert-payment", 0, 0L, "1", payload
        );
        record.headers().add("payment-type", "COMPLETED".getBytes());
        Acknowledgment acknowledgment = mock(Acknowledgment.class);

        consumer.consume(record, acknowledgment);
        consumer.consume(record, acknowledgment);

        assertThat(processedEventRepository.count()).isOne();
        verify(acknowledgment, times(2)).acknowledge();
    }
}
