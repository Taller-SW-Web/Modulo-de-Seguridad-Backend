-- H6-DAV-03: habilita la cuota de búsquedas de Retail en bases ya desplegadas.
-- Resolver primero esta migración y confirmar su transacción antes de repetir la búsqueda.
ALTER TYPE public.tipo_limite ADD VALUE IF NOT EXISTS 'BUSQUEDA_DOCUMENTO';
