-- V110 — Valores de enum que faltan en producción (H6, búsqueda por documento de Retail).
-- schema.sql los agregó el 2-oct (acuerdos A6-A9, ADR-007), pero la base de producción se creó
-- antes: igual que documento_hmac (V107). Sin 'BUSQUEDA_DOCUMENTO', la cuota de
-- POST /usuarios/busqueda-documento falla con «sintaxis de entrada no es válida para el enum
-- tipo_limite» y la API responde 500. Idempotente: si el valor ya existe, no hace nada.
-- 'ACTIVACION' (RF-03.5) entró en el mismo cambio; se asegura por la misma razón.
ALTER TYPE tipo_limite ADD VALUE IF NOT EXISTS 'BUSQUEDA_DOCUMENTO';
ALTER TYPE proposito_token ADD VALUE IF NOT EXISTS 'ACTIVACION';
