package io.concert.infra.repository.jpa;

import io.concert.infra.entity.ReservationEntity;
import io.concert.support.type.ReservationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ReservationJpaRepository extends JpaRepository<ReservationEntity, Long> {

//    Optional<ReservationEntity> findByReservationId(Long reservationId);

    List<ReservationEntity> findByStatusAndReservationAtBefore(ReservationStatus status, LocalDateTime localDateTime);

    List<ReservationEntity> findByConcertIdAndScheduleIdAndSeatId(Long concertId, Long scheduleId, Long seatId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE reservation r SET r.status = :newStatus " +
            "WHERE r.id = :reservationId AND r.status = :expectedStatus")
    int changeStatusIfMatches(
            @Param("reservationId") Long reservationId,
            @Param("expectedStatus") ReservationStatus expectedStatus,
            @Param("newStatus") ReservationStatus newStatus
    );
}
