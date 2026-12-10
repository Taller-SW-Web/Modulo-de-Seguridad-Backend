package com.marketplace.auth_service.auditoria.application.service;

import com.marketplace.auth_service.auditoria.application.dto.FiltrosAuditoria;
import com.marketplace.auth_service.auditoria.application.dto.RegistroSeguro;
import com.marketplace.auth_service.auditoria.application.port.in.AuditoriaPort;
import com.marketplace.auth_service.auditoria.application.port.out.AuditoriaPersistenciaPort;
import com.marketplace.auth_service.auditoria.application.port.out.ConsultaAuditoriaPersistenciaPort;
import com.marketplace.auth_service.auditoria.domain.model.ActorTipo;
import com.marketplace.auth_service.auditoria.domain.model.RegistroAuditoria;
import com.marketplace.auth_service.auditoria.domain.model.Resultado;
import com.marketplace.auth_service.shared.domain.ActorUsuario;
import com.marketplace.auth_service.shared.domain.ContextoPeticion;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ConsultaAuditoriaServiceTest {
    @Test
    void conservaTotalYAuditaLaConsultaDespuesDeLeerLaPagina() {
        var persistencia = mock(ConsultaAuditoriaPersistenciaPort.class);
        var auditoria = mock(AuditoriaPort.class);
        var fecha = Instant.parse("2026-12-03T19:00:00Z");
        var servicio = new ConsultaAuditoriaService(persistencia, auditoria, Clock.fixed(fecha, ZoneOffset.UTC));
        var admin = new ActorUsuario(UUID.randomUUID(), UUID.randomUUID(), Set.of(), Set.of());
        var cuenta = UUID.randomUUID();
        var filtros = new FiltrosAuditoria(cuenta, null, "ROL_ASIGNADO", "EXITO", null, null, null, 2, 50);
        var evento = RegistroAuditoria.nuevo(UUID.randomUUID(), "ROL_ASIGNADO", Resultado.EXITO, ActorTipo.USUARIO,
                admin.sub().toString(), cuenta, fecha, null, null, Map.of("rol", "VENDEDOR"));
        when(persistencia.listar(filtros)).thenReturn(new AuditoriaPersistenciaPort.Pagina(List.of(evento), 51));

        var pagina = servicio.consultar(admin, new ContextoPeticion(null, null, UUID.randomUUID()), filtros);

        assertThat(pagina.total()).isEqualTo(51);
        assertThat(pagina.registros()).singleElement().extracting(RegistroSeguro::registroId).isEqualTo(evento.registroId());
        var registro = ArgumentCaptor.forClass(RegistroSeguro.class);
        var orden = inOrder(persistencia, auditoria);
        orden.verify(persistencia).listar(filtros);
        orden.verify(auditoria).registrarNoCriticaTrasCommit(registro.capture());
        assertThat(registro.getValue().accion()).isEqualTo("AUDITORIA_CONSULTADA");
        assertThat(registro.getValue().actorId()).isEqualTo(admin.sub().toString());
        assertThat(registro.getValue().objetivoUsuarioId()).isEqualTo(cuenta);
        assertThat(registro.getValue().detalle()).containsEntry("accion", "ROL_ASIGNADO").containsEntry("pagina", "2");
    }
}
