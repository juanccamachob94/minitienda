package com.minitienda.orders.order;

import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import org.mockito.Mock;

import com.minitienda.orders.inventory.InventoryClient;
import com.minitienda.orders.inventory.ProductInfo;

import org.mockito.InjectMocks;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.math.BigDecimal;
import java.util.Optional;

import org.mockito.ArgumentCaptor;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {
    @Mock
    private OrderRepository orders;

    @Mock
    private OrderProcedures procedures;

    @Mock
    private InventoryClient inventory;

    @InjectMocks
    private OrderService service;

    @Test
    void siUnSkuNoExisteNoCreaElPedido() {
        when(inventory.findBySkus(List.of("KB-001", "NOPE")))
            .thenReturn(List.of(new ProductInfo("KB-001", new BigDecimal("1299"))));

        CreateOrderRequest request = new CreateOrderRequest(
            "ana@test.com",
            List.of(
                new CreateOrderRequest.Item("KB-001", 1),
                new CreateOrderRequest.Item("NOPE", 1)
            )
        );

        assertThatThrownBy(() -> service.create(request))
            .isInstanceOf(InvalidOrderException.class)
            .hasMessage("Productos inexistentes: NOPE");

        verify(procedures, never()).createOrder(anyString(), anyList());
    }

    @Test
    void usaElPrecioDeInventarioYNoElDelCliente() {
        when(inventory.findBySkus(List.of("KB-001")))
                .thenReturn(List.of(new ProductInfo("KB-001", new BigDecimal("1299"))));

        when(procedures.createOrder(eq("ana@test.com"), anyList())).thenReturn(7L);
        when(orders.findWithItemsById(7L)).thenReturn(Optional.empty());

        CreateOrderRequest request = new CreateOrderRequest(
            "ana@test.com",
            List.of(
                new CreateOrderRequest.Item("KB-001", 2)
            )
        );

        // El pedido no existe en el mock del repositorio: sólo nos interesa qué recibió createOrder.
        assertThatThrownBy(() -> service.create(request)).isInstanceOf(OrderNotFoundException.class);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<OrderLine>> lines = ArgumentCaptor.forClass(List.class);

        verify(procedures).createOrder(eq("ana@test.com"), lines.capture());
        assertThat(lines.getValue()).containsExactly(new OrderLine("KB-001", 2, new BigDecimal("1299")));
    }
}
