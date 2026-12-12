package com.marketplace.auth_service.auditoria.application.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record FiltrosAuditoria(UUID objetivoUsuarioId, String actorId, String accion, String resultado,
                               String ip, OffsetDateTime desde, OffsetDateTime hasta, int pagina, int tamano) {
}
