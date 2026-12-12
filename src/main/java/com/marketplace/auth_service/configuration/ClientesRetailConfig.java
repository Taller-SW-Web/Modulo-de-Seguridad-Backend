package com.marketplace.auth_service.configuration;

import com.marketplace.auth_service.auditoria.application.port.in.AuditoriaPort;
import com.marketplace.auth_service.autorizacion.application.port.in.AutorizacionPort;
import com.marketplace.auth_service.autorizacion.application.port.in.RolClienteInicialInterna;
import com.marketplace.auth_service.perfil.adapter.out.crypto.ProtectorDocumentoAesGcm;
import com.marketplace.auth_service.perfil.adapter.out.persistence.adapter.DocumentoRetailAdapter;
import com.marketplace.auth_service.perfil.application.port.in.DocumentoRetailPort;
import com.marketplace.auth_service.usuario.adapter.out.capacidad.EfectosClientesRetailAdapter;
import com.marketplace.auth_service.usuario.adapter.out.capacidad.LimpiezaClientesRetail;
import com.marketplace.auth_service.usuario.adapter.out.persistence.adapter.CuotaBusquedaRetail;
import com.marketplace.auth_service.usuario.adapter.out.persistence.adapter.PurgaCuentasRetail;
import com.marketplace.auth_service.usuario.application.port.in.ClientesRetailPort;
import com.marketplace.auth_service.usuario.application.port.in.CuentasPort;
import com.marketplace.auth_service.usuario.application.port.out.CorreoActivacionPort;
import com.marketplace.auth_service.usuario.application.port.out.CuentasRetailPort;
import com.marketplace.auth_service.usuario.application.port.out.HuellaCorreoPort;
import com.marketplace.auth_service.usuario.application.service.ClientesRetailService;
import java.time.Clock;
import java.util.Arrays;
import java.util.Base64;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
public class ClientesRetailConfig {
    @Bean
    @ConditionalOnProperty(name = {"g7.documento.aes-key", "g7.documento.hmac-key", "g7.documento.key-id"})
    ProtectorDocumentoAesGcm protectorDocumento(Environment entorno) {
        byte[] aes = null;
        byte[] hmac = null;
        try {
            aes = Base64.getDecoder().decode(entorno.getRequiredProperty("g7.documento.aes-key"));
            hmac = Base64.getDecoder().decode(entorno.getRequiredProperty("g7.documento.hmac-key"));
            return new ProtectorDocumentoAesGcm(entorno.getRequiredProperty("g7.documento.key-id"), aes, hmac);
        } finally {
            if (aes != null) Arrays.fill(aes, (byte) 0);
            if (hmac != null) Arrays.fill(hmac, (byte) 0);
        }
    }

    @Bean
    DocumentoRetailPort documentoRetail(JdbcTemplate jdbc, ObjectProvider<ProtectorDocumentoAesGcm> criptografia) {
        return new DocumentoRetailAdapter(jdbc, criptografia);
    }

    @Bean
    LimpiezaClientesRetail limpiezaClientesRetail(JdbcTemplate jdbc, AuditoriaPort auditoria,
                                                   PlatformTransactionManager transacciones,
                                                   ObjectProvider<Clock> relojes) {
        return new LimpiezaClientesRetail(new PurgaCuentasRetail(jdbc), auditoria,
                relojes.getIfAvailable(Clock::systemUTC), transacciones);
    }

    @Bean
    ClientesRetailPort clientesRetail(CuentasRetailPort altas, CuentasPort cuentas, AutorizacionPort autorizacion,
                                      RolClienteInicialInterna roles, AuditoriaPort auditoria,
                                      DocumentoRetailPort documentos, JdbcTemplate jdbc, HuellaCorreoPort huellas,
                                      PlatformTransactionManager transacciones, CorreoActivacionPort correo,
                                      ObjectProvider<Clock> relojes) {
        var efectos = new EfectosClientesRetailAdapter(autorizacion, roles, auditoria, documentos,
                new CuotaBusquedaRetail(jdbc, huellas), transacciones);
        return new ClientesRetailService(altas, cuentas, efectos, correo, relojes.getIfAvailable(Clock::systemUTC));
    }
}
