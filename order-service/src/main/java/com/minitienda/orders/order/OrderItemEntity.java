package com.minitienda.orders.order;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Id;
import jakarta.persistence.Column;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.JoinColumn;

import jakarta.persistence.FetchType;

import java.math.BigDecimal;
import lombok.Getter;

@Entity
@Table(name = "ORDER_ITEMS")
@Immutable
@Getter
public class OrderItemEntity {
    @Id
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ORDER_ID")
    private OrderEntity order;

    private String sku;

    private Integer quantity;

    @Column(name = "UNIT_PRICE")
    private BigDecimal unitPrice;

    @Column(name = "LINE_TOTAL", insertable = false, updatable = false)
    private BigDecimal lineTotal;

    protected OrderItemEntity() {
    }
}
