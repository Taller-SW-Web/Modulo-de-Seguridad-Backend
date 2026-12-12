package com.marketplace.auth_service.usuario.adapter.out.persistence.adapter;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.JdbcTemplate;

public final class PurgaCuentasRetail {
    private final JdbcTemplate jdbc;

    public PurgaCuentasRetail(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int eliminarPendientes(Instant corte) {
        // Un alta asistida sin términos es distinta de un registro público originado en Retail.
        // SKIP LOCKED deja para el siguiente ciclo cualquier cuenta que se esté activando.
        return jdbc.update("""
                delete from usuario where id in (
                    select id from usuario
                    where canal_origen = 'RETAIL' and estado = 'PENDIENTE_VERIFICACION'
                      and not acepta_terminos and creado_en <= ?
                    order by creado_en, id
                    limit 500
                    for update skip locked
                )
                """, corte.atOffset(ZoneOffset.UTC));
    }
}
