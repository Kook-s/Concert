package io.concert.infra.repository.jpa;

import io.concert.infra.entity.OutboxEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface OutboxJpaRepository extends JpaRepository<OutboxEntity, Long> {
    Optional<OutboxEntity> findByUuid(String uuid);
    List<OutboxEntity> findByStatusIn(List<String> statuses);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OutboxEntity o SET o.status = :status, o.processedAt = :processedAt WHERE o.uuid = :uuid")
    int updateStatus(
            @Param("uuid") String uuid,
            @Param("status") String status,
            @Param("processedAt") LocalDateTime processedAt
    );
}
