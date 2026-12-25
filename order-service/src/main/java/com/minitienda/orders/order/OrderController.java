package com.minitienda.orders.order;

import java.util.List;
import java.net.URI;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.http.ResponseEntity;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    public ResponseEntity<OrderResponse> create(CreateOrderRequest request) {
        OrderResponse order = orderService.create(request);

        return ResponseEntity.created(URI.create("/api/orders/" + order.id())).body(order);

    }

    @GetMapping
    public List<OrderResponse> findAll(@RequestParam(required = false) String customerEmail) {
        return orderService.findAll(customerEmail);
    }

    @GetMapping("/{id}")
    public OrderResponse findById(@PathVariable long id) {
        return orderService.findById(id);
    }
}
