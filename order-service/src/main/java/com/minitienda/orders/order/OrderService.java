package com.minitienda.orders.order;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import com.minitienda.orders.inventory.InventoryClient;
import com.minitienda.orders.inventory.ProductInfo;

import java.util.function.Function;


@Service
public class OrderService {
    private final OrderRepository orders;

    private final OrderProcedures procedures;
    private final InventoryClient inventory;

    public OrderService(OrderRepository orders, OrderProcedures procedures, InventoryClient inventory) {
        this.orders = orders;
        this.procedures = procedures;
        this.inventory = inventory;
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

    public OrderResponse create(CreateOrderRequest request) {
        List<String> skus = request.items().stream().map(CreateOrderRequest.Item::sku).distinct().toList();

        Map<String, ProductInfo> catalog = inventory.findBySkus(skus).stream()
            .collect(Collectors.toMap(ProductInfo::sku, Function.identity()));

        List<String> missing = skus.stream().filter(sku -> !catalog.containsKey(sku)).toList();

        if (!missing.isEmpty())
            throw new InvalidOrderException("Productos inexistentes: " + String.join(", ", missing));

        List<OrderLine> lines = request.items().stream()
            .map(item -> new OrderLine(item.sku(), item.quantity(), catalog.get(item.sku()).price())).toList();

        long id = procedures.createOrder(request.customerEmail(), lines);
        return load(id);
    }

    private OrderResponse load(long id) {
        return orders.findWithItemsById(id)
            .map(OrderResponse::from)
            .orElseThrow(() -> new OrderNotFoundException("El pedido " + id + " no existe"));
    }
}
