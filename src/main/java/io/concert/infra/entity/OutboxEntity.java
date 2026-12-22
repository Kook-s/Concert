package io.concert.infra.entity;

import io.concert.domain.model.OutboxEvent;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(uniqueConstraints = {
        @UniqueConstraint(name = "uk_outbox_uuid", columnNames = "uuid")
})
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OutboxEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String topic;

    @Column(nullable = false)
    private String eventKey;

    @Lob
    @Column(nullable = false)
    private String payload;

    @Column(nullable = false)
    private String type;

    @Column(nullable = false)
    private String status;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column
    private LocalDateTime processedAt;

    @Column(nullable = false, updatable = false)
    private String uuid;

    public OutboxEvent of() {
        return OutboxEvent.builder()
                .id(id)
                .topic(topic)
                .key(eventKey)
                .payload(payload)
                .type(type)
                .status(status)
                .createdAt(createdAt)
                .uuid(uuid)
                .build();
    }

    public static OutboxEntity from(OutboxEvent event) {
        return OutboxEntity.builder()
                .id(event.getId())
                .topic(event.getTopic())
                .eventKey(event.getKey())
                .payload(event.getPayload())
                .type(event.getType())
                .status(event.getStatus())
                .createdAt(event.getCreatedAt())
                .uuid(event.getUuid())
                .build();
    }
}
