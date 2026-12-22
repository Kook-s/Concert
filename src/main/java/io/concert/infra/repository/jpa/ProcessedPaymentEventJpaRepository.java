package io.concert.infra.repository.jpa;

import io.concert.infra.entity.ProcessedPaymentEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedPaymentEventJpaRepository extends JpaRepository<ProcessedPaymentEventEntity, Long> {

    boolean existsByEventUuid(String eventUuid);
}
