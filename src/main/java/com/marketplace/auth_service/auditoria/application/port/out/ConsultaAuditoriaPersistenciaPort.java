package com.marketplace.auth_service.auditoria.application.port.out;

import com.marketplace.auth_service.auditoria.application.dto.FiltrosAuditoria;

public interface ConsultaAuditoriaPersistenciaPort {
    AuditoriaPersistenciaPort.Pagina listar(FiltrosAuditoria filtros);
}
