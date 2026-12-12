package com.marketplace.auth_service.usuario.application.dto;

import java.util.Locale;

/** Datos validados por el adaptador HTTP. El documento nunca se incluye en los logs. */
public record SolicitudClienteRetail(String correo, String nombres, String apellidos,
                                     String celular, String tipoDocumento, String numeroDocumento) {
    public SolicitudClienteRetail {
        correo = correo.strip().toLowerCase(Locale.ROOT);
        nombres = nombres.strip();
        apellidos = apellidos.strip();
        if (numeroDocumento != null) numeroDocumento = numeroDocumento.strip();
    }

    @Override
    public String toString() {
        return "SolicitudClienteRetail[REDACTADO]";
    }
}
