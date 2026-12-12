package com.marketplace.auth_service.perfil.application.port.in;

import java.util.Optional;
import java.util.UUID;

public interface DocumentoRetailPort {
    boolean guardar(UUID id, String tipo, String numero);
    Optional<UUID> identificar(String tipo, String numero);
    String enmascarar(String numero);

    final class NoDisponible extends RuntimeException {
        public NoDisponible() {
            super("Protección de documento no disponible");
        }
    }
}
