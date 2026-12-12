package com.marketplace.auth_service.usuario.adapter.out.persistence.adapter;

import com.marketplace.auth_service.usuario.adapter.out.persistence.entity.UsuarioJpaEntity;
import com.marketplace.auth_service.usuario.adapter.out.persistence.repository.UsuarioJpaRepository;
import com.marketplace.auth_service.usuario.application.dto.SolicitudClienteRetail;
import com.marketplace.auth_service.usuario.application.port.out.CuentasPersonalPort;
import com.marketplace.auth_service.usuario.application.port.out.CuentasRetailPort;
import com.marketplace.auth_service.usuario.domain.model.CanalOrigen;
import com.marketplace.auth_service.usuario.domain.model.CuentaPendiente;
import com.marketplace.auth_service.usuario.domain.model.CuentaPersonalNueva;
import com.marketplace.auth_service.usuario.domain.model.EstadoCuenta;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cuentas de personal (SPEC-03): nacen {@code PENDIENTE_VERIFICACION}, con el correo sin verificar y
 * {@code acepta_terminos = false} (ck_usuario_terminos admite fecha y versión nulas). Esa bandera es lo
 * que distingue una cuenta creada por otra persona de un registro público pendiente, que siempre nace
 * con los términos aceptados.
 */
@Transactional(propagation = Propagation.MANDATORY)
public class CuentasPersonalJpaAdapter implements CuentasPersonalPort, CuentasRetailPort {
    private final UsuarioJpaRepository usuarios;

    public CuentasPersonalJpaAdapter(UsuarioJpaRepository usuarios) {
        this.usuarios = usuarios;
    }

    @Override
    public boolean crear(CuentaPersonalNueva cuenta) {
        return insertar(cuenta.id(), cuenta.correo(), cuenta.nombres(), cuenta.apellidos(),
                null, CanalOrigen.WEB, cuenta.creadaEn());
    }

    @Override
    public boolean crearClienteRetail(UUID id, SolicitudClienteRetail solicitud, Instant ahora) {
        return insertar(id, solicitud.correo(), solicitud.nombres(), solicitud.apellidos(),
                solicitud.celular(), CanalOrigen.RETAIL, ahora);
    }

    private boolean insertar(UUID id, String correo, String nombres, String apellidos,
                             String celular, CanalOrigen canal, Instant ahora) {
        if (usuarios.findByCorreo(correo).isPresent()) return false;
        var entity = new UsuarioJpaEntity();
        entity.setId(id);
        entity.setCorreo(correo);
        entity.setNombres(nombres);
        entity.setApellidos(apellidos);
        entity.setCelular(celular);
        entity.setEstado(EstadoCuenta.PENDIENTE_VERIFICACION);
        entity.setCorreoVerificado(false);
        entity.setCelularVerificado(false);
        entity.setMfaHabilitado(false);
        entity.setAceptaTerminos(false);
        entity.setCanalOrigen(canal);
        entity.setCreadoEn(ahora.atOffset(ZoneOffset.UTC));
        try {
            usuarios.saveAndFlush(entity);
        } catch (DataIntegrityViolationException correoConcurrente) {
            // uq_usuario_correo_lower: otra alta ganó la carrera; la transacción ya no sirve y se revierte.
            return false;
        }
        return true;
    }

    @Override
    public Optional<CuentaPendiente> bloquearReemitible(String correoNormalizado) {
        // Se bloquea antes de mirar el estado: una activación que gane el bloqueo deja la cuenta ACTIVO y
        // aquí ya no se reemite. Las cuentas que no cumplen quedan bloqueadas hasta el fin de la transacción,
        // como cualquier alta que choca con un correo existente.
        return usuarios.lockByCorreo(correoNormalizado)
                .filter(cuenta -> cuenta.getEstado() == EstadoCuenta.PENDIENTE_VERIFICACION)
                .filter(cuenta -> !cuenta.isAceptaTerminos())
                .map(cuenta -> new CuentaPendiente(cuenta.getId(), cuenta.getCorreo(), cuenta.getNombres(),
                        cuenta.getCanalOrigen()));
    }

    @Override
    public boolean bloquearSinActivar(UUID usuarioId) {
        return usuarios.lockById(usuarioId)
                .filter(cuenta -> cuenta.getEstado() == EstadoCuenta.PENDIENTE_VERIFICACION)
                .filter(cuenta -> !cuenta.isAceptaTerminos())
                .isPresent();
    }

    @Override
    public void activar(UUID usuarioId, String versionTerminos, Instant ahora) {
        var cuenta = usuarios.lockById(usuarioId).orElseThrow();
        var momento = ahora.atOffset(ZoneOffset.UTC);
        cuenta.setEstado(EstadoCuenta.ACTIVO);
        cuenta.setCorreoVerificado(true);
        cuenta.setAceptaTerminos(true);
        cuenta.setFechaAceptacion(momento);
        cuenta.setVersionTerminos(versionTerminos);
        cuenta.setActualizadoEn(momento);
        usuarios.saveAndFlush(cuenta);
    }
}
