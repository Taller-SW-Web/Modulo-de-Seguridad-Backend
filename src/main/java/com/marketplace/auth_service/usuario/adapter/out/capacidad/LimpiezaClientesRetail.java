package com.marketplace.auth_service.usuario.adapter.out.capacidad;

import com.marketplace.auth_service.auditoria.application.dto.RegistroSeguro;
import com.marketplace.auth_service.auditoria.application.port.in.AuditoriaPort;
import com.marketplace.auth_service.usuario.adapter.out.persistence.adapter.PurgaCuentasRetail;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public final class LimpiezaClientesRetail {
    private final PurgaCuentasRetail cuentas;
    private final AuditoriaPort auditoria;
    private final Clock reloj;
    private final TransactionTemplate transaccion;

    public LimpiezaClientesRetail(PurgaCuentasRetail cuentas, AuditoriaPort auditoria, Clock reloj,
                                  PlatformTransactionManager transacciones) {
        this.cuentas = cuentas;
        this.auditoria = auditoria;
        this.reloj = reloj;
        this.transaccion = new TransactionTemplate(transacciones);
    }

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 3_600_000)
    public void ejecutar() {
        var ahora = reloj.instant();
        transaccion.executeWithoutResult(estado -> {
            int borradas = cuentas.eliminarPendientes(ahora.minus(Duration.ofDays(30)));
            if (borradas > 0) {
                auditoria.registrarNoCriticaTrasCommit(new RegistroSeguro(UUID.randomUUID(),
                        "CUENTA_SIN_ACTIVAR_ELIMINADA", "EXITO", "SISTEMA", null, null,
                        ahora, null, null, Map.of("cantidad", Integer.toString(borradas), "via", "RETAIL")));
            }
        });
    }
}
