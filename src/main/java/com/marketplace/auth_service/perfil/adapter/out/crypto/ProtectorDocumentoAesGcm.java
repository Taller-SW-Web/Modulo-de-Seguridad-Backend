package com.marketplace.auth_service.perfil.adapter.out.crypto;

import com.marketplace.auth_service.perfil.application.port.in.DocumentoRetailPort;
import com.marketplace.auth_service.perfil.application.port.out.ProtectorDocumento;
import com.marketplace.auth_service.perfil.domain.model.DocumentoNoLegibleException;
import com.marketplace.auth_service.perfil.domain.model.DocumentoProtegido;
import com.marketplace.auth_service.perfil.domain.model.TipoDocumento;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class ProtectorDocumentoAesGcm implements ProtectorDocumento {
    private static final int TAMANO_NONCE = 12;
    private static final String VERSION = "v1:";
    private final String keyId;
    private final SecretKeySpec aes;
    private final SecretKeySpec hmac;
    private final SecureRandom aleatorio = new SecureRandom();

    public ProtectorDocumentoAesGcm(String keyId, byte[] aes, byte[] hmac) {
        if (keyId.isBlank() || keyId.length() > 50 || aes.length != 32 || hmac.length < 32
                || Arrays.equals(aes, hmac)) {
            throw new IllegalArgumentException("Configuración criptográfica de documentos inválida");
        }
        this.keyId = keyId;
        this.aes = new SecretKeySpec(aes, "AES");
        this.hmac = new SecretKeySpec(hmac, "HmacSHA256");
    }

    public String huella(TipoDocumento tipo, String numero) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(hmac);
            mac.update(bytes("G7-DOCUMENTO-v1:" + tipo.name() + ":"));
            return HexFormat.of().formatHex(mac.doFinal(bytes(numero)));
        } catch (GeneralSecurityException e) {
            throw new DocumentoRetailPort.NoDisponible();
        }
    }

    public DocumentoProtegido cifrar(TipoDocumento tipo, String numero) {
        byte[] nonce = new byte[TAMANO_NONCE];
        aleatorio.nextBytes(nonce);
        try {
            byte[] contenido = cifrador(Cipher.ENCRYPT_MODE, tipo, nonce).doFinal(bytes(numero));
            byte[] sobre = Arrays.copyOf(nonce, TAMANO_NONCE + contenido.length);
            System.arraycopy(contenido, 0, sobre, TAMANO_NONCE, contenido.length);
            return new DocumentoProtegido(tipo, VERSION + Base64.getEncoder().encodeToString(sobre),
                    keyId, huella(tipo, numero));
        } catch (GeneralSecurityException e) {
            throw new DocumentoRetailPort.NoDisponible();
        }
    }

    @Override
    public String descifrar(DocumentoProtegido documento) {
        if (!keyId.equals(documento.keyId()) || !documento.cifrado().startsWith(VERSION)) {
            throw new DocumentoNoLegibleException("Versión o clave de documento no disponible");
        }
        try {
            byte[] sobre = Base64.getDecoder().decode(documento.cifrado().substring(VERSION.length()));
            if (sobre.length <= TAMANO_NONCE + 16) {
                throw new DocumentoNoLegibleException("Sobre de documento inválido");
            }
            byte[] nonce = Arrays.copyOf(sobre, TAMANO_NONCE);
            byte[] claro = cifrador(Cipher.DECRYPT_MODE, documento.tipo(), nonce)
                    .doFinal(sobre, TAMANO_NONCE, sobre.length - TAMANO_NONCE);
            try {
                return new String(claro, StandardCharsets.UTF_8);
            } finally {
                Arrays.fill(claro, (byte) 0);
            }
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new DocumentoNoLegibleException("No se pudo leer el documento protegido");
        }
    }

    private Cipher cifrador(int modo, TipoDocumento tipo, byte[] nonce) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(modo, aes, new GCMParameterSpec(128, nonce));
        cipher.updateAAD(bytes("G7-DOCUMENTO-v1:" + keyId + ":" + tipo.name()));
        return cipher;
    }

    private static byte[] bytes(String valor) {
        return valor.getBytes(StandardCharsets.UTF_8);
    }
}
