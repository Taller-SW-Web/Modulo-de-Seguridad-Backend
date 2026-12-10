package com.marketplace.auth_service.auditoria.application.port.in;

import com.marketplace.auth_service.auditoria.application.dto.FiltrosAuditoria;
import com.marketplace.auth_service.auditoria.application.dto.PaginaActividad;
import com.marketplace.auth_service.shared.domain.ActorUsuario;
import com.marketplace.auth_service.shared.domain.ContextoPeticion;

/** Consulta desde una frontera que exige el permiso actual de auditoría. */
public interface ConsultaAuditoriaPort {
    PaginaActividad consultar(ActorUsuario actor, ContextoPeticion contexto, FiltrosAuditoria filtros);
}
