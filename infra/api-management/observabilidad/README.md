# Observabilidad de la pasarela (FEAT-19, H6)

Responde **qué módulo usa la pasarela, qué llama y cómo le va**. Cada módulo llama
con su propia clave de suscripción, cuyo nombre es su `client_id`. La pasarela envía
cada petición a Application Insights (`g7-seguridad-insights`) con ese nombre en
`customDimensions['Subscription Name']`.

## Dónde verlo

| Qué | Dónde |
|---|---|
| **Panel** (workbook «G7 — Uso de la pasarela por módulo») | Portal → `g7-seguridad-insights` → **Libros** (Workbooks), o el enlace que imprime `publicar_panel.py` |
| **Consultas sueltas** | Portal → `g7-seguridad-insights` → **Registros** (Logs) → Queries hub → buscar «G7 pasarela» |
| **Archivos** | Esta carpeta: un `.kql` por consulta |

## Consultas

| Archivo | Para qué | En la demo |
|---|---|---|
| `01-resumen.kql` | Llamadas, módulos activos, % de éxito y p95 | Abrir con esto |
| `02-quien-llamo.kql` | **Qué módulo hizo las peticiones**: llamadas, errores, primera y última | **Imprescindible** |
| `03-claves-sin-uso.kql` | Las 8 claves y cuáles ya tienen tráfico | **Imprescindible**: integración con otros módulos |
| `04-trafico-en-el-tiempo.kql` | Llamadas por hora de cada módulo | Gráfico |
| `05-operaciones-por-modulo.kql` | Qué operaciones del contrato usa cada módulo | **Imprescindible** |
| `06-codigos-de-respuesta.kql` | Códigos y su significado (401 sin clave, 403, 429…) | Seguridad |
| `07-protecciones-de-la-pasarela.kql` | Lo que frenó la pasarela: sin clave y por límite | Seguridad |
| `08-latencia.kql` | Tiempo total, del backend y lo que añade la pasarela | Rendimiento |
| `09-ultimos-errores.kql` | Últimos errores con su Request Id | Observabilidad: seguir una petición |

Todas filtran `| where timestamp > ago(7d)`. En el panel ese filtro es el selector
**Periodo**.

## Guion sugerido para la demo (3 minutos)

1. Abrir el panel con el periodo en «Últimos 7 días». Resumen: llamadas y módulos activos.
2. «¿Qué módulos usan la pasarela?»: cada fila es un módulo identificado por su clave.
3. «Claves entregadas y su uso»: quién ya está integrado y quién no.
4. «¿Qué usa cada módulo?»: por ejemplo, G1 emite tokens y consulta direcciones.
5. «Protecciones»: llamar sin clave en vivo (`curl` sin la cabecera → 401) y refrescar.
6. «Latencia»: la pasarela agrega alrededor de 1 ms; el resto es el backend.

## Publicar o actualizar

Con `az login` hecho con la cuenta dueña de la suscripción:

```bash
python infra/api-management/observabilidad/publicar_panel.py
```

Crea o actualiza el workbook y el paquete de consultas `g7-seguridad-consultas`
(identificadores fijos: no duplica). Ninguno de los dos tiene costo. Para cambiar una
consulta, edita su `.kql` y vuelve a ejecutarlo.

## Si los números no cuadran

Usa el portal o la API del workspace. `az monitor app-insights query` devolvió el
9-dic solo los datos más recientes (138 llamadas de G1 frente a 2029 en el
workspace), así que no sirve para contar.
