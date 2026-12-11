package com.marketplace.auth_service.usuario.application.port.out;

import com.marketplace.auth_service.shared.domain.ActorUsuario;
import com.marketplace.auth_service.shared.domain.ContextoPeticion;
import com.marketplace.auth_service.shared.domain.Permiso;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

public interface EfectosClientesRetailPort {
    <T> T enTransaccion(Supplier<T> operacion, Predicate<T> confirmar);
    void exigirPermiso(ActorUsuario actor, Permiso permiso);
    void asignarRolCliente(UUID id);
    boolean guardarDocumento(UUID id, String tipo, String numero);
    Optional<UUID> identificarPorDocumento(String tipo, String numero);
    boolean esCliente(UUID id);
    Duration reservarBusqueda(UUID vendedor, Instant ahora);
    String enmascarar(String numero);
    void auditarCreacion(UUID id, ActorUsuario actor, ContextoPeticion contexto, Instant ahora);
    void auditarBusqueda(UUID id, String resultado, ActorUsuario actor, ContextoPeticion contexto, Instant ahora);
}
