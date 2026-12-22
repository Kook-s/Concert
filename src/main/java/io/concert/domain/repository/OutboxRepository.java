package io.concert.domain.repository;

import io.concert.domain.model.OutboxEvent;
import io.concert.support.type.OutboxStatus;

import java.util.List;

public interface OutboxRepository {

    void save(OutboxEvent event);

    OutboxEvent findByUuid(String uuid);

    List<OutboxEvent> findRetryableEvents();

    void updateStatus(String uuid, OutboxStatus status);
}
