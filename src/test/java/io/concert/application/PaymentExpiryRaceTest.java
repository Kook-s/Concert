package io.concert.application;

import io.concert.IntegrationTestSupport;
import io.concert.application.facade.PaymentFacade;
import io.concert.application.scheduler.SeatScheduler;
import io.concert.domain.model.Reservation;
import io.concert.domain.model.Seat;
import io.concert.domain.repository.ConcertRepository;
import io.concert.domain.repository.ReservationRepository;
import io.concert.domain.service.PointService;
import io.concert.domain.service.QueueService;
import io.concert.infra.entity.ReservationEntity;
import io.concert.infra.repository.jpa.ReservationJpaRepository;
import io.concert.support.exception.CoreException;
import io.concert.support.code.ErrorType;
import io.concert.support.type.ReservationStatus;
import io.concert.support.type.SeatStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

/**
 * 결제 제한 시간이 끝나는 순간에 결제와 만료 스케줄러가 겹치는 두 순서를 고정해 검증한다.
 */
@SpringBootTest
class PaymentExpiryRaceTest extends IntegrationTestSupport {

    private static final Long USER_ID = 1L;
    private static final Long RESERVATION_ID = 1L;
    private static final long CHARGED = 100_000L;

    @Autowired
    private PaymentFacade paymentFacade;
    @Autowired
    private SeatScheduler seatScheduler;
    @Autowired
    private QueueService queueService;
    @Autowired
    private ConcertRepository concertRepository;
    @Autowired
    private ReservationJpaRepository reservationJpaRepository;
    @SpyBean
    private ReservationRepository reservationRepository;
    @SpyBean
    private PointService pointService;

    private Seat seat;
    private String token;

    @BeforeEach
    void setUp() {
        token = queueService.issueToken(USER_ID).token();
        pointService.chargePoint(USER_ID, CHARGED);

        seat = concertRepository.findSeat(1L).assign();
        concertRepository.saveSeat(seat);
        reservationRepository.save(Reservation.builder()
                .id(RESERVATION_ID)
                .concertId(1L)
                .scheduleId(1L)
                .seatId(seat.id())
                .userId(USER_ID)
                .status(ReservationStatus.PAYMENT_WAITING)
                .reservationAt(LocalDateTime.now().minusMinutes(4))
                .build());
    }

    @Test
    void 스케줄러가_만료_대상을_읽은_뒤_결제가_끝나면_결제_상태를_유지한다() {
        doAnswer(invocation -> {
            List<Reservation> targets = readWaitingReservations();
            runInOtherThread(this::pay);
            return targets;
        }).when(reservationRepository).findExpiredReservation(any(), any());

        seatScheduler.manageAvailableSeats();

        assertThat(reservationRepository.findById(RESERVATION_ID).status()).isEqualTo(ReservationStatus.COMPLETED);
        assertThat(concertRepository.findSeat(seat.id()).status()).isEqualTo(SeatStatus.UNAVAILABLE);
    }

    @Test
    void 결제가_예약을_읽은_뒤_만료되면_결제를_실패시키고_포인트를_유지한다() {
        doAnswer(invocation -> readWaitingReservations())
                .when(reservationRepository).findExpiredReservation(any(), any());
        doAnswer(invocation -> {
            runInOtherThread(seatScheduler::manageAvailableSeats);
            return invocation.callRealMethod();
        }).doCallRealMethod().when(pointService).getPoint(USER_ID);

        assertThatThrownBy(this::pay)
                .isInstanceOf(CoreException.class)
                .hasMessageContaining(ErrorType.PAYMENT_TIMEOUT.getMessage());

        assertThat(reservationRepository.findById(RESERVATION_ID).status()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(concertRepository.findSeat(seat.id()).status()).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(pointService.getPoint(USER_ID).amount()).isEqualTo(CHARGED);
    }

    private void pay() {
        paymentFacade.processPayment("userId:" + USER_ID, token, RESERVATION_ID, USER_ID);
    }

    private List<Reservation> readWaitingReservations() {
        return reservationJpaRepository
                .findByStatusAndReservationAtBefore(ReservationStatus.PAYMENT_WAITING, LocalDateTime.now())
                .stream()
                .map(ReservationEntity::of)
                .toList();
    }

    private void runInOtherThread(Runnable task) {
        CompletableFuture.runAsync(task).orTimeout(20, TimeUnit.SECONDS).join();
    }
}
