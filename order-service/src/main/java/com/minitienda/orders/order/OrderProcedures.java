package com.minitienda.orders.order;

import org.springframework.stereotype.Repository;

import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.SqlOutParameter;

import java.math.BigDecimal;
import java.sql.Types;

import java.util.List;
import java.util.Map;

import org.springframework.dao.DataAccessException;

import org.springframework.transaction.annotation.Transactional;

import com.minitienda.orders.db.OracleErrors;

/**
 * Las escrituras de pedidos: siempre a través de PKG_ORDERS.
 * OrderProcedures
 */
@Repository
public class OrderProcedures {
    private final SimpleJdbcCall createOrder;
    private final JsonMapper jsonMapper;

    public OrderProcedures(JdbcTemplate jdbcTemplate, JsonMapper jsonMapper) {
        this.createOrder = buildCreateOrder(jdbcTemplate);
        this.jsonMapper = jsonMapper;
    }

    @Transactional
    public long createOrder(String customerEmail, List<OrderLine> lines) {
        try {
            BigDecimal id = this.createOrder.executeFunction(
                BigDecimal.class,
                Map.of(
                    "p_customer_email", customerEmail,
                    "p_items_json", this.jsonMapper.writeValueAsString(lines)
                )
            );

            return id.longValue();
        } catch (DataAccessException ex) {
            throw translate(ex);
        }
    }

    private static SimpleJdbcCall buildCreateOrder(JdbcTemplate jdbcTemplate) {
        return new SimpleJdbcCall(jdbcTemplate)
            .withCatalogName("pkg_orders")
            .withFunctionName("create_order")
            .withoutProcedureColumnMetaDataAccess()
            .declareParameters(
                new SqlOutParameter("return", Types.NUMERIC),
                new SqlParameter("p_customer_email", Types.VARCHAR),
                new SqlParameter("p_items_json", Types.CLOB)
            );
    }

    private static RuntimeException translate(DataAccessException ex) {
        String message = OracleErrors.businessMessage(ex);

        return switch (OracleErrors.errorCode(ex)) {
            case OracleErrors.INVALID_ORDER -> new InvalidOrderException(message);
            default -> ex;
        };
    }
}
