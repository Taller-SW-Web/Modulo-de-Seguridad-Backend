package com.marketplace.auth_service.auditoria.application.service;

import com.marketplace.auth_service.auditoria.application.dto.FiltrosAuditoria;
import com.marketplace.auth_service.auditoria.application.dto.PaginaActividad;
import com.marketplace.auth_service.auditoria.application.dto.RegistroSeguro;
import com.marketplace.auth_service.auditoria.application.port.in.AuditoriaPort;
import com.marketplace.auth_service.auditoria.application.port.in.ConsultaAuditoriaPort;
import com.marketplace.auth_service.auditoria.application.port.out.ConsultaAuditoriaPersistenciaPort;
import com.marketplace.auth_service.shared.domain.ActorUsuario;
import com.marketplace.auth_service.shared.domain.ContextoPeticion;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class ConsultaAuditoriaService implements ConsultaAuditoriaPort {
    private final ConsultaAuditoriaPersistenciaPort persistencia;
    private final AuditoriaPort auditoria;
    private final Clock reloj;

    public ConsultaAuditoriaService(ConsultaAuditoriaPersistenciaPort persistencia,
                                    AuditoriaPort auditoria, Clock reloj) {
        this.persistencia = Objects.requireNonNull(persistencia);
        this.auditoria = Objects.requireNonNull(auditoria);
        this.reloj = Objects.requireNonNull(reloj);
    }

    @Override
    public PaginaActividad consultar(ActorUsuario actor, ContextoPeticion contexto, FiltrosAuditoria filtros) {
        var pagina = persistencia.listar(filtros);
        Map<String, String> detalle = new HashMap<>();
        agregar(detalle, "actorId", filtros.actorId());
        agregar(detalle, "accion", filtros.accion());
        agregar(detalle, "resultado", filtros.resultado());
        agregar(detalle, "ip", filtros.ip());
        agregar(detalle, "desde", filtros.desde());
        agregar(detalle, "hasta", filtros.hasta());
        agregar(detalle, "pagina", filtros.pagina());
        agregar(detalle, "tamano", filtros.tamano());
        auditoria.registrarNoCriticaTrasCommit(new RegistroSeguro(UUID.randomUUID(), "AUDITORIA_CONSULTADA",
                "EXITO", "USUARIO", actor.sub().toString(), filtros.objetivoUsuarioId(), reloj.instant(),
                contexto.ip(), contexto.agente(), detalle));
        return new PaginaActividad(pagina.registros().stream().map(AuditoriaService::aSeguro).toList(), pagina.total());
    }

    private static void agregar(Map<String, String> detalle, String clave, Object valor) {
        if (valor != null) {
            detalle.put(clave, valor.toString());
        }
    }
}
