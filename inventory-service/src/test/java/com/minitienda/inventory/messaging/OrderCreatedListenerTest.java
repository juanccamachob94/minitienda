package com.minitienda.inventory.messaging;

import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;
import org.mockito.InjectMocks;

import com.minitienda.inventory.reservation.ReservationService;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;

@ExtendWith(MockitoExtension.class)
class OrderCreatedListenerTest {
    @Mock
    private ReservationService reservations;

    @Mock
    private InventoryResultPublisher publisher;

    @InjectMocks
    private OrderCreatedListener listener;

    @Test
    void unEventoSinItemsSeRechazaSinTocarLaBase() {
        OrderCreatedEvent event = eventWith(null);

        assertThatThrownBy(() -> listener.onOrderCreated(event, 0, 0L))
            .isInstanceOf(InvalidOrderEventException.class)
            .hasMessageContaining("6003");

        verify(reservations, never()).reserve(anyLong(), anyList());
        verify(publisher, never()).publish(anyLong(), any());
    }

    @Test
    void unEventoConItemsVaciosTambienSeRechaza() {
        OrderCreatedEvent event = eventWith(List.of());

        assertThatThrownBy(() -> listener.onOrderCreated(event, 0, 0L))
            .isInstanceOf(InvalidOrderEventException.class);

        verify(reservations, never()).reserve(anyLong(), anyList());
    }

    private static OrderCreatedEvent eventWith(List<OrderCreatedEvent.Item> items) {
        return new OrderCreatedEvent(
            "e-1",
            Instant.now(),
            6003L,
            "a@b.test",
            BigDecimal.TEN,
            items
        );
    }
}
