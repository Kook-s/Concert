package io.concert.infra.entity;

import io.concert.domain.model.Payment;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity(name = "payment")
@Builder
@Table(uniqueConstraints = {
        @UniqueConstraint(name = "uk_payment_reservation", columnNames = "reservation_id")
})
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class PaymentEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reservation_id", nullable = false)
    private ReservationEntity reservation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private UserEntity user;

    private int amount;

    private LocalDateTime paymentAt;

    public Payment of(){
        return Payment.builder()
                .id(id)
                .reservationId(reservation.getId())
                .userId(user.getId())
                .amount(amount)
                .paymentAt(paymentAt)
                .build();
    }

    public static PaymentEntity from(Payment payment){
        return PaymentEntity.builder()
                .id(payment.id())
                .reservation(ReservationEntity.builder().id(payment.reservationId()).build())
                .user(UserEntity.builder().id(payment.userId()).build())
                .amount(payment.amount())
                .paymentAt(payment.paymentAt())
                .build();
    }

}
