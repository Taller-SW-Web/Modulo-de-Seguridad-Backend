package com.marketplace.auth_service.usuario.adapter.out.persistence.adapter;

import com.marketplace.auth_service.usuario.application.port.out.HuellaCorreoPort;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public final class CuotaBusquedaRetail {
    private static final Duration VENTANA = Duration.ofHours(1);
    private static final int MAXIMO = 60;
    private final JdbcTemplate jdbc;
    private final HuellaCorreoPort huellas;

    public CuotaBusquedaRetail(JdbcTemplate jdbc, HuellaCorreoPort huellas) {
        this.jdbc = jdbc;
        this.huellas = huellas;
    }

    public Duration reservar(UUID vendedor, Instant ahora) {
        String clave = huellas.generar("BUSQUEDA_DOCUMENTO:" + vendedor);
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, clave);
        var momento = ahora.atOffset(ZoneOffset.UTC);
        var desde = momento.minus(VENTANA);
        // Si existe la fila 60 más reciente, esa fila es la primera que debe salir de la ventana.
        var anteriores = jdbc.query("""
                select creado_en from solicitud_limitada
                where tipo = 'BUSQUEDA_DOCUMENTO' and clave_hash = ? and creado_en > ?
                order by creado_en desc
                limit 1 offset ?
                """, (fila, indice) -> fila.getObject(1, OffsetDateTime.class), clave, desde, MAXIMO - 1);
        if (!anteriores.isEmpty()) {
            return Duration.between(momento, anteriores.getFirst().plus(VENTANA));
        }
        jdbc.update("""
                insert into solicitud_limitada(tipo, clave_hash, creado_en)
                values ('BUSQUEDA_DOCUMENTO', ?, ?)
                """, clave, momento);
        return Duration.ZERO;
    }
}
