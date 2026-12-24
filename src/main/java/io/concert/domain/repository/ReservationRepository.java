package io.concert.domain.repository;

import io.concert.domain.model.Reservation;
import io.concert.support.type.ReservationStatus;

import java.time.LocalDateTime;
import java.util.List;

public interface ReservationRepository {
    Reservation save(Reservation reservation);

    Reservation findById(Long reservationId);

    List<Reservation> findByConcertIdAndScheduleIdAndSeatId(Long concertId, Long scheduleId, Long seatId);

    List<Reservation> findExpiredReservation(ReservationStatus reservationStatus, LocalDateTime localDateTime);

    // 결제 대기 상태일 때만 상태를 바꾼다. 결제와 만료 중 먼저 반영된 쪽만 true 를 받는다.
    boolean changeStatusIfPaymentWaiting(Long reservationId, ReservationStatus newStatus);
}
