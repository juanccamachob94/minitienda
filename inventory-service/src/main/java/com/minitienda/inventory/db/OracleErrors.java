package com.minitienda.inventory.db;

import java.sql.SQLException;

import org.springframework.dao.DataAccessException;

/**
 * Códigos de error que lanza PKG_INVENTORY con RAISE_APPLICATION_ERROR
 * Deben coincidir con las constantes de la especificación del paquete (R__pkg_inventory.sql)
 */
public final class OracleErrors {
    public static final int INVALID_INPUT = 20101;
    public static final int PRODUCT_NOT_FOUND = 20102;

    private OracleErrors() {
    }

    /**
     * Devuelve el código ORA-xxxxx de la excepción, o 0 si no viene de Oracle
     */
    public static int errorCode(DataAccessException ex) {
        return ex.getCause() instanceof SQLException sql ? sql.getErrorCode() : 0;
    }
}
