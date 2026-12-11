package com.marketplace.auth_service.usuario.domain.exception;

public final class DocumentoRetailNoDisponibleException extends RuntimeException {
    public DocumentoRetailNoDisponibleException() {
        super("Protección de documento no disponible");
    }
}
