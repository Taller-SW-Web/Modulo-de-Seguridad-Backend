package com.marketplace.auth_service.usuario.application.port.in;

import com.marketplace.auth_service.shared.domain.ActorUsuario;
import com.marketplace.auth_service.shared.domain.ContextoPeticion;
import com.marketplace.auth_service.usuario.application.dto.SolicitudClienteRetail;
import java.time.Duration;
import java.util.UUID;

public interface ClientesRetailPort {
    Alta registrar(ActorUsuario actor, SolicitudClienteRetail solicitud, ContextoPeticion contexto);

    Busqueda buscar(ActorUsuario actor, String tipo, String numero, ContextoPeticion contexto);

    sealed interface Alta {
        record Creada(UUID id) implements Alta {}
        enum Rechazo implements Alta { CORREO, DOCUMENTO }
    }

    sealed interface Busqueda {
        record Encontrado(UUID id, String nombreCompleto, String documentoEnmascarado, String estado)
                implements Busqueda {}
        record Limitada(Duration espera) implements Busqueda {}
        enum Ausente implements Busqueda { NO_ENCONTRADO }
    }
}
