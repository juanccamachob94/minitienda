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
import java.util.HashMap;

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
    private final SimpleJdbcCall changeStatus;
    private final JsonMapper jsonMapper;

    public OrderProcedures(JdbcTemplate jdbcTemplate, JsonMapper jsonMapper) {
        this.createOrder = buildCreateOrder(jdbcTemplate);
        this.changeStatus = buildChangeStatus(jdbcTemplate);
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

    @Transactional
    public boolean changeStatus(long orderId, OrderStatus newStatus, String reason) {
        try {
            Map<String, Object> params = new HashMap<>();
            params.put("p_order_id", orderId);
            params.put("p_new_status", newStatus.name());
            params.put("p_reason", reason);

            BigDecimal changed = changeStatus.executeFunction(BigDecimal.class, params);

            return changed.intValue() == 1;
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

    private static SimpleJdbcCall buildChangeStatus(JdbcTemplate jdbcTemplate) {
        return new SimpleJdbcCall(jdbcTemplate)
            .withCatalogName("pkg_orders")
            .withFunctionName("change_status")
            .withoutProcedureColumnMetaDataAccess()
            .declareParameters(
                new SqlOutParameter("return", Types.NUMERIC),
                new SqlParameter("p_order_id", Types.NUMERIC),
                new SqlParameter("p_new_status", Types.VARCHAR),
                new SqlParameter("p_reason", Types.VARCHAR)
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
