package com.marketplace.auth_service.auditoria.adapter.in.web;

import com.marketplace.auth_service.auditoria.application.dto.PaginaActividad;
import com.marketplace.auth_service.auditoria.application.dto.RegistroSeguro;
import com.marketplace.auth_service.auditoria.application.port.in.ConsultaAuditoriaPort;
import com.marketplace.auth_service.autorizacion.application.port.in.AutorizacionPort;
import com.marketplace.auth_service.autorizacion.domain.exception.AccesoDenegadoException;
import com.marketplace.auth_service.configuration.SeguridadConfig;
import com.marketplace.auth_service.identidad.application.dto.AccesoValidado;
import com.marketplace.auth_service.identidad.application.port.in.FirmaPort;
import com.marketplace.auth_service.identidad.application.port.out.AuditoriaAccesoPort;
import com.marketplace.auth_service.shared.domain.Permiso;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ConsultaAuditoriaController.class)
@Import({SeguridadConfig.class, ConsultaAuditoriaController.class})
class ConsultaAuditoriaHttpTest {
    @SpringBootConfiguration
    static class Aplicacion { }

    private static final String RUTA = "/api/v1/auditoria";
    private static final UUID USUARIO = UUID.randomUUID();

    @Autowired MockMvc http;
    @MockitoBean FirmaPort firma;
    @MockitoBean AutorizacionPort autorizacion;
    @MockitoBean AuditoriaAccesoPort auditoriaAcceso;
    @MockitoBean ConsultaAuditoriaPort consulta;

    @BeforeEach
    void preparar() {
        when(firma.validar("acceso")).thenReturn(new AccesoValidado(USUARIO, UUID.randomUUID(),
                List.of("ADMIN_SISTEMA"), List.of("auditoria.ver"), Instant.now().plusSeconds(900)));
    }

    @Test
    void exigeUnaSesion() throws Exception {
        http.perform(get(RUTA)).andExpect(status().isUnauthorized());
        verifyNoInteractions(consulta);
    }

    @Test
    void niegaYAuditaCuandoElPermisoYaNoEstaVigenteAunqueFigureEnElToken() throws Exception {
        doThrow(new AccesoDenegadoException(USUARIO, Permiso.AUDITORIA_VER))
                .when(autorizacion).exigirPermiso(any(), eq(Permiso.AUDITORIA_VER));
        http.perform(get(RUTA).header("Authorization", "Bearer acceso"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SCOPE_INSUFICIENTE"));
        verify(auditoriaAcceso).accesoDenegado(argThat(denegacion ->
                RUTA.equals(denegacion.ruta()) && USUARIO.toString().equals(denegacion.actorId())));
        verifyNoInteractions(consulta);
    }

    @Test
    void consultaConLosFiltrosYPaginaDelContrato() throws Exception {
        var evento = new RegistroSeguro(UUID.randomUUID(), "ROL_ASIGNADO", "EXITO", "USUARIO",
                USUARIO.toString(), USUARIO, Instant.parse("2026-12-03T15:30:00Z"),
                "192.0.2.10", "Agente de prueba", Map.of("rol", "VENDEDOR"));
        when(consulta.consultar(any(), any(), any())).thenReturn(new PaginaActividad(List.of(evento), 1));
        http.perform(get(RUTA).header("Authorization", "Bearer acceso")
                        .param("objetivoUsuarioId", USUARIO.toString()).param("accion", "ROL_ASIGNADO")
                        .param("desde", "2026-12-03T00:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.pagina").value(1))
                .andExpect(jsonPath("$.tamano").value(50))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.registros[0].id").value(evento.registroId().toString()))
                .andExpect(jsonPath("$.registros[0].fecha").value("2026-12-03T15:30:00Z"))
                .andExpect(jsonPath("$.registros[0].detalle.rol").value("VENDEDOR"));
        verify(consulta).consultar(any(), any(), argThat(filtros ->
                USUARIO.equals(filtros.objetivoUsuarioId()) && "ROL_ASIGNADO".equals(filtros.accion())));
    }

    @Test
    void rechazaUnaPaginaQueExcedeElContrato() throws Exception {
        http.perform(get(RUTA).header("Authorization", "Bearer acceso").param("tamano", "201"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDACION"));
        verifyNoInteractions(consulta);
    }

    @Test
    void rechazaUnDesplazamientoQueJpaNoPuedeRepresentar() throws Exception {
        http.perform(get(RUTA).header("Authorization", "Bearer acceso").param("pagina", "2147483647"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDACION"));
        verifyNoInteractions(consulta);
    }
}
