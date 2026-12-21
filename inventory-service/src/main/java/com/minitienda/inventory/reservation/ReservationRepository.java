package com.minitienda.inventory.reservation;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.Map;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.stereotype.Repository;

import tools.jackson.databind.json.JsonMapper;

@Repository
public class ReservationRepository {
    private static final int INVALID_INPUT = 20101;

    private final SimpleJdbcCall reserveStock;
    private final JsonMapper jsonMapper;

    public ReservationRepository(JdbcTemplate jdbcTemplate, JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
        this.reserveStock = buildReserveStock(jdbcTemplate);
    }

    public ReservationResult reserve(long orderId, List<ReservationLine> lines) {
        try {
            return buildReservationResult(this.executeReserveStock(orderId, lines));
        } catch(DataAccessException ex) {
            if (oracleErrorCode(ex) == INVALID_INPUT)
                throw new InvalidReservationException(orderId, ex);
            throw ex;
        }
    }

    private Map<String, Object> executeReserveStock(long orderId, List<ReservationLine> lines) {
        return this.reserveStock.execute(this.buildProcedureParams(orderId, lines));
    }

    private Map<String, Object> buildProcedureParams(long orderId, List<ReservationLine> lines) {
        return Map.of(
        "p_order_id", orderId,
        "p_items_json", this.jsonMapper.writeValueAsString(lines)
        );
    }

    private static int oracleErrorCode(DataAccessException ex) {
        return ex.getCause() instanceof SQLException sql ? sql.getErrorCode() : 0;
    }

    private static ReservationResult buildReservationResult(Map<String, Object> out) {
        ReservationStatus status = ReservationStatus.valueOf((String) out.get("o_status"));
        String reason = (String) out.get("o_reason");
        boolean replayed = ((BigDecimal) out.get("o_replayed")).intValue() == 1;

        return new ReservationResult(status, reason, replayed);
    }

    private static SimpleJdbcCall buildReserveStock(JdbcTemplate jdbcTemplate) {
        return new SimpleJdbcCall(jdbcTemplate)
            .withCatalogName("pkg_inventory")
            .withProcedureName("reserve_stock")
            .withoutProcedureColumnMetaDataAccess()
            .declareParameters(
                new SqlParameter("p_order_id", Types.NUMERIC),
                new SqlParameter("p_items_json", Types.CLOB),
                new SqlOutParameter("o_status", Types.VARCHAR),
                new SqlOutParameter("o_reason", Types.VARCHAR),
                new SqlOutParameter("o_replayed", Types.NUMERIC)
            );
    }
}
