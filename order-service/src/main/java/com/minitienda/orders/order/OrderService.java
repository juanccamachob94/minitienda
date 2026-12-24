package com.minitienda.orders.order;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
public class OrderService {
    private final OrderRepository orders;

    public OrderService(OrderRepository orders) {
        this.orders = orders;
    }

    @Transactional(readOnly = true)
    public OrderResponse findById(long id) {
        return load(id);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> findAll(String customerEmail) {
        List<OrderEntity> found = customerEmail == null || customerEmail.isBlank()
            ? orders.findTop50ByOrderByCreatedAtDesc()
            : orders.findByCustomerEmailOrderByCreatedAtDesc(customerEmail.trim().toLowerCase(Locale.ROOT));

        return found.stream().map(OrderResponse::from).toList();
    }

    private OrderResponse load(long id) {
        return orders.findWithItemsById(id)
            .map(OrderResponse::from)
            .orElseThrow(() -> new OrderNotFoundException("El pedido " + id + " no existe"));
    }
}
