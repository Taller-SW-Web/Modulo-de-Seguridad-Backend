package com.marketplace.auth_service.usuario.adapter.out.capacidad;

import com.marketplace.auth_service.auditoria.application.dto.RegistroSeguro;
import com.marketplace.auth_service.auditoria.application.port.in.AuditoriaPort;
import com.marketplace.auth_service.autorizacion.application.port.in.AutorizacionPort;
import com.marketplace.auth_service.autorizacion.application.port.in.RolClienteInicialInterna;
import com.marketplace.auth_service.perfil.application.port.in.DocumentoRetailPort;
import com.marketplace.auth_service.shared.domain.ActorUsuario;
import com.marketplace.auth_service.shared.domain.ContextoPeticion;
import com.marketplace.auth_service.shared.domain.Permiso;
import com.marketplace.auth_service.shared.domain.Rol;
import com.marketplace.auth_service.usuario.adapter.out.persistence.adapter.CuotaBusquedaRetail;
import com.marketplace.auth_service.usuario.application.port.out.EfectosClientesRetailPort;
import com.marketplace.auth_service.usuario.domain.exception.DocumentoRetailNoDisponibleException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class EfectosClientesRetailAdapter implements EfectosClientesRetailPort {
    private final AutorizacionPort autorizacion;
    private final RolClienteInicialInterna roles;
    private final AuditoriaPort auditoria;
    private final DocumentoRetailPort documentos;
    private final CuotaBusquedaRetail cuota;
    private final TransactionTemplate transaccion;

    public EfectosClientesRetailAdapter(AutorizacionPort autorizacion, RolClienteInicialInterna roles,
                                        AuditoriaPort auditoria, DocumentoRetailPort documentos,
                                        CuotaBusquedaRetail cuota, PlatformTransactionManager transacciones) {
        this.autorizacion = autorizacion;
        this.roles = roles;
        this.auditoria = auditoria;
        this.documentos = documentos;
        this.cuota = cuota;
        this.transaccion = new TransactionTemplate(transacciones);
    }

    @Override
    public <T> T enTransaccion(Supplier<T> operacion, Predicate<T> confirmar) {
        return transaccion.execute(estado -> {
            T resultado = operacion.get();
            if (!confirmar.test(resultado)) estado.setRollbackOnly();
            return resultado;
        });
    }

    @Override
    public void exigirPermiso(ActorUsuario actor, Permiso permiso) {
        autorizacion.exigirPermiso(actor, permiso);
    }

    @Override
    public void asignarRolCliente(UUID id) {
        roles.asignar(id);
    }

    @Override
    public boolean guardarDocumento(UUID id, String tipo, String numero) {
        try {
            return documentos.guardar(id, tipo, numero);
        } catch (DocumentoRetailPort.NoDisponible e) {
            throw new DocumentoRetailNoDisponibleException();
        }
    }

    @Override
    public Optional<UUID> identificarPorDocumento(String tipo, String numero) {
        try {
            return documentos.identificar(tipo, numero);
        } catch (DocumentoRetailPort.NoDisponible e) {
            throw new DocumentoRetailNoDisponibleException();
        }
    }

    @Override
    public boolean esCliente(UUID id) {
        return autorizacion.resolver(id).roles().contains(Rol.CLIENTE);
    }

    @Override
    public Duration reservarBusqueda(UUID vendedor, Instant ahora) {
        return cuota.reservar(vendedor, ahora);
    }

    @Override
    public String enmascarar(String numero) {
        return documentos.enmascarar(numero);
    }

    @Override
    public void auditarCreacion(UUID id, ActorUsuario actor, ContextoPeticion contexto, Instant ahora) {
        registrar("USUARIO_CREADO", "EXITO", id, actor, contexto, ahora);
    }

    @Override
    public void auditarBusqueda(UUID id, String resultado, ActorUsuario actor, ContextoPeticion contexto, Instant ahora) {
        registrar("BUSQUEDA_POR_DOCUMENTO", resultado, id, actor, contexto, ahora);
    }

    private void registrar(String accion, String resultado, UUID id, ActorUsuario actor,
                           ContextoPeticion contexto, Instant ahora) {
        auditoria.registrarCritica(new RegistroSeguro(UUID.randomUUID(), accion, resultado, "USUARIO",
                actor.sub().toString(), id, ahora, contexto.ip(), contexto.agente(), Map.of("via", "RETAIL")));
    }
}
