package io.concert.infra.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "processed_payment_event",
        uniqueConstraints = @UniqueConstraint(name = "uk_processed_payment_event_uuid", columnNames = "event_uuid")
)
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProcessedPaymentEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_uuid", nullable = false, updatable = false)
    private String eventUuid;

    @Column(nullable = false, updatable = false)
    private LocalDateTime processedAt;

    public static ProcessedPaymentEventEntity from(String eventUuid) {
        return ProcessedPaymentEventEntity.builder()
                .eventUuid(eventUuid)
                .processedAt(LocalDateTime.now())
                .build();
    }
}
