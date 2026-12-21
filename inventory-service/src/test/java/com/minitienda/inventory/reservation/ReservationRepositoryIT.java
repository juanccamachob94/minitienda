package com.minitienda.inventory.reservation;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.oracle.OracleContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ImportAutoConfiguration(JacksonAutoConfiguration.class)
@Import(ReservationRepository.class)
@Testcontainers
class ReservationRepositoryIT {
    @Container
    @ServiceConnection
    static OracleContainer oracle = new OracleContainer("gvenzl/oracle-free:23-slim-faststart");

    @Autowired
    ReservationRepository repository;

    @Autowired
    JdbcClient jdbc;

    @Test
    void reservaVariasLineasYDescuentaElStock() {
        int teclados = available("KB-001");
        int monitores = available("MON-32");

        ReservationResult result = repository.reserve(
            1,
            List.of(
                new ReservationLine("KB-001", 2),
                new ReservationLine("MON-32", 1)
            )
        );

        assertThat(result).isEqualTo(new ReservationResult(ReservationStatus.RESERVED, null, false));
        assertThat(available("KB-001")).isEqualTo(teclados - 2);
        assertThat(available("MON-32")).isEqualTo(monitores - 1);
    }

    @Test
    void rechazaTodoElPedidoSiUnaLineaNoAlcanza() {
        int teclados = available("KB-001");
        ReservationResult result = repository.reserve(
            2,
            List.of(
                new ReservationLine("KB-001", 1),
                new ReservationLine("MON-32", 999)
            )
        );

        assertThat(result.status()).isEqualTo(ReservationStatus.REJECTED);
        assertThat(result.reason()).contains("MON-32");
        assertThat(available("KB-001")).isEqualTo(teclados);
    }

    @Test
    void elMismoPedidoDosVecesNoDescuentaDosVeces() {
        int teclados = available("KB-001");
        List<ReservationLine> lines = List.of(new ReservationLine("KB-001", 2));

        ReservationResult first = repository.reserve(3, lines);
        ReservationResult second = repository.reserve(3, lines);

        assertThat(first.replayed()).isFalse();
        assertThat(second.replayed()).isTrue();
        assertThat(second.status()).isEqualTo(ReservationStatus.RESERVED);
        assertThat(available("KB-001")).isEqualTo(teclados - 2);
    }

    @Test
    void unPedidoSinLineasLanzaInvalidReservation() {
        assertThatThrownBy(() -> repository.reserve(4, List.of()))
            .isInstanceOf(InvalidReservationException.class)
            .hasMessageContaining("4");
    }

    private int available(String sku) {
        return jdbc.sql("SELECT available FROM stock WHERE sku = :sku")
            .param("sku", sku)
            .query(Integer.class)
            .single();
    }
}
