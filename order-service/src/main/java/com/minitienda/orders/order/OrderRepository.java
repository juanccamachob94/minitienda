package com.minitienda.orders.order;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<OrderEntity, Long> {
    @EntityGraph(attributePaths = "items")
    List<OrderEntity> findByCustomerEmailOrderByCreatedAtDesc(String customerEmail);

    @EntityGraph(attributePaths = "items")
    List<OrderEntity> findTop50ByOrderByCreatedAtDesc();

    @EntityGraph(attributePaths = "items")
    Optional<OrderEntity> findWithItemsById(Long id);
}
