package io.concert.domain.component.port;

import io.concert.domain.model.PaymentEvent;

import java.util.concurrent.CompletableFuture;

public interface MessageProducer {

    CompletableFuture<Void> send(PaymentEvent event);
}
