package com.minitienda.orders.report;

import java.sql.Types;
import java.util.List;

import javax.sql.DataSource;

import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ReportRepository {

    private final SimpleJdbcCall dailySales;

    public ReportRepository(DataSource dataSource) {
        this.dailySales = new SimpleJdbcCall(dataSource)
            .withCatalogName("pkg_orders")
            .withFunctionName("daily_sales")
            .withoutProcedureColumnMetaDataAccess()
            .declareParameters(
                // El cursor que devuelve la función: Spring lo recorre con el RowMapper y lo cierra
                new SqlOutParameter("return", Types.REF_CURSOR, new DataClassRowMapper<>(DailySales.class)),
                new SqlParameter("p_days", Types.NUMERIC));
    }

    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public List<DailySales> dailySales(int days) {
        return (List<DailySales>) dailySales.execute(days).get("return");
    }
}
