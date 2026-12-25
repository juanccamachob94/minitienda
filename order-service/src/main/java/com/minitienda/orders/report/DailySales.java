package com.minitienda.orders.report;

import java.math.BigDecimal;

public record DailySales(String day, int orders, BigDecimal revenue) {
}
