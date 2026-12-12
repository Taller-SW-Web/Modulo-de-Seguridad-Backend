package com.marketplace.auth_service.usuario.application.service;

import com.marketplace.auth_service.shared.domain.ActorUsuario;
import com.marketplace.auth_service.shared.domain.ContextoPeticion;
import com.marketplace.auth_service.shared.domain.Permiso;
import com.marketplace.auth_service.usuario.application.dto.SolicitudClienteRetail;
import com.marketplace.auth_service.usuario.application.port.in.ClientesRetailPort;
import com.marketplace.auth_service.usuario.application.port.in.CuentasPort;
import com.marketplace.auth_service.usuario.application.port.out.CorreoActivacionPort;
import com.marketplace.auth_service.usuario.application.port.out.CuentasRetailPort;
import com.marketplace.auth_service.usuario.application.port.out.EfectosClientesRetailPort;
import java.time.Clock;
import java.util.UUID;

public final class ClientesRetailService implements ClientesRetailPort {
    private final CuentasRetailPort altas;
    private final CuentasPort cuentas;
    private final EfectosClientesRetailPort efectos;
    private final CorreoActivacionPort correo;
    private final Clock reloj;

    public ClientesRetailService(CuentasRetailPort altas, CuentasPort cuentas, EfectosClientesRetailPort efectos,
                                 CorreoActivacionPort correo, Clock reloj) {
        this.altas = altas;
        this.cuentas = cuentas;
        this.efectos = efectos;
        this.correo = correo;
        this.reloj = reloj;
    }

    @Override
    public Alta registrar(ActorUsuario actor, SolicitudClienteRetail solicitud, ContextoPeticion contexto) {
        return efectos.enTransaccion(() -> {
            efectos.exigirPermiso(actor, Permiso.CLIENTE_REGISTRAR);
            var ahora = reloj.instant();
            UUID id = UUID.randomUUID();
            if (!altas.crearClienteRetail(id, solicitud, ahora)) return Alta.Rechazo.CORREO;
            if (solicitud.tipoDocumento() != null
                    && !efectos.guardarDocumento(id, solicitud.tipoDocumento(), solicitud.numeroDocumento())) {
                return Alta.Rechazo.DOCUMENTO;
            }
            efectos.asignarRolCliente(id);
            efectos.auditarCreacion(id, actor, contexto, ahora);
            correo.enviar(id, solicitud.correo(), solicitud.nombres());
            return new Alta.Creada(id);
        }, resultado -> resultado instanceof Alta.Creada);
    }

    @Override
    public Busqueda buscar(ActorUsuario actor, String tipo, String numero, ContextoPeticion contexto) {
        return efectos.enTransaccion(() -> {
            efectos.exigirPermiso(actor, Permiso.CLIENTE_BUSCAR);
            var ahora = reloj.instant();
            var espera = efectos.reservarBusqueda(actor.sub(), ahora);
            if (!espera.isZero()) {
                efectos.auditarBusqueda(null, "FALLO", actor, contexto, ahora);
                return new Busqueda.Limitada(espera);
            }
            var encontrada = efectos.identificarPorDocumento(tipo, numero)
                    .flatMap(cuentas::leer)
                    .filter(cuenta -> "ACTIVO".equals(cuenta.estadoEfectivo())
                            || "PENDIENTE_VERIFICACION".equals(cuenta.estadoEfectivo()))
                    .filter(cuenta -> efectos.esCliente(cuenta.id()));
            if (encontrada.isEmpty()) {
                efectos.auditarBusqueda(null, "FALLO", actor, contexto, ahora);
                return Busqueda.Ausente.NO_ENCONTRADO;
            }
            var cuenta = encontrada.get();
            efectos.auditarBusqueda(cuenta.id(), "EXITO", actor, contexto, ahora);
            return new Busqueda.Encontrado(cuenta.id(), cuenta.nombreCompleto(), efectos.enmascarar(numero),
                    cuenta.estadoEfectivo());
        }, resultado -> true);
    }
}
