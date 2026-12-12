package com.marketplace.auth_service.usuario.application.port.out;

import com.marketplace.auth_service.usuario.application.dto.SolicitudClienteRetail;
import java.time.Instant;
import java.util.UUID;

public interface CuentasRetailPort {
    boolean crearClienteRetail(UUID id, SolicitudClienteRetail solicitud, Instant ahora);
}
