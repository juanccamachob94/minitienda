package com.minitienda.orders.order;

import jakarta.persistence.Id;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;

import org.hibernate.annotations.Immutable;

import java.util.List;
import java.util.ArrayList;

import java.math.BigDecimal;

import java.time.Instant;

import lombok.Getter;

@Entity
@Table(name = "ORDERS")
@Immutable
@Getter
public class OrderEntity {

    @Id
    private Long id;

    @Column(name = "CUSTOMER_EMAIL")
    private String customerEmail;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    @Column(name = "STATUS_REASON")
    private String statusReason;

    private BigDecimal total;

    @Column(name = "CREATED_AT")
    private Instant createdAt;

    @Column(name = "UPDATED_AT")
    private Instant updatedAt;

    @OneToMany(mappedBy = "order")
    @OrderBy("sku")
    private List<OrderItemEntity> items = new ArrayList<>();

    protected OrderEntity() {
    }
}
