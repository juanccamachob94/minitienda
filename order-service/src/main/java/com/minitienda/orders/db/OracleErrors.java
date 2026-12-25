package com.minitienda.orders.db;

import java.sql.SQLException;
import org.springframework.dao.DataAccessException;

/**
 * Códigos de error que lanza PKG_ODES con RAISE_APPLICATION_ERROR.
 * Deben coincidir las constantes de la especificación del paquete (R__pkg_orders.sql)
 * OracleErrors
 */
public final class OracleErrors {
    public static final int INVALID_ORDER = 20001;
    public static final int ORDER_NOT_FOUND = 20002;
    public static final int NVALID_TRANSITION = 20003;

    private OracleErrors() {
    }

    /**
     * Devuelve el código ORA-xxxxx de la excepción, o 0 si no viene de Oracle
     * @param ex
     * @return
     */
    public static int errorCode(DataAccessException ex) {
        return ex.getCause() instanceof SQLException sql ? sql.getErrorCode() : 0;
    }

    /**
     * Mensaje de negocio sin el prefijo ni la pila PL/SQL
     * "ORA-20001: El pedido repite un SKU\nORA-06512: ..." -> "El pedido repite un SKU"
     * @param ex
     * @return
     */
    public static String businessMessage(DataAccessException ex) {
        String message = ex.getCause() instanceof SQLException sql ? sql.getMessage() : ex.getMessage();
        String firstLine = message.lines().findFirst().orElse(message);
        return firstLine.replaceFirst("^ORA-\\d+:", "");
    }
}
