# Pasarela de API Management (FEAT-19)

**Dueño:** Sergio (PO). **Decisión:** ADR-010 del repo de documentación: Azure
API Management en plan Consumption, con Azure for Students.

**Estado:** desplegado y probado el 10-nov-2026. Desde el H6 (dic-2026) es la
entrada recomendada para los seis módulos, con una clave por cliente técnico.

| Dato | Valor |
|---|---|
| URL de la pasarela | `https://g7-seguridad-apim.azure-api.net/seguridad/v1` |
| Instancia | `g7-seguridad-apim`, plan Consumption |
| Grupo de recursos | `g7-seguridad` |
| Región | South Central US |
| Suscripción | Azure for Students de Sergio (UNMSM) |

La clave de suscripción no está en el repositorio: la tiene Sergio y se pide por
canal privado. La evidencia está en `docs/evidencia/h5/FEAT-19.md` del repo de
documentación.

La pasarela es una segunda entrada a la misma API. La URL directa
(`https://g7-auth-service.onrender.com/api/v1`) **sigue funcionando y no se
apaga**: es el respaldo si la pasarela falla. Ver «Módulos por la pasarela».

## Archivos

| Archivo | Para qué |
|---|---|
| `main.bicep` | Crea la instancia, importa la API, aplica la política y crea una suscripción por módulo y una de demostración |
| `politica-api.xml` | Clave de suscripción obligatoria, CORS para la SPA de G7 y límite de 300 peticiones por minuto por suscripción |
| `openapi-apim.json` | Las 20 operaciones que se publican (integración, sesión, registro y recuperación de clientes de G1, y alta de dirección del checkout), en OpenAPI 3.0. **Generado**: no se edita a mano |
| `generar_openapi_apim.py` | Regenera el archivo anterior desde el contrato del repo de documentación |
| `probar_pasarela.py` | Comprueba equivalencia, acceso, CORS y límite, y escribe la tabla de evidencia |

## FEAT-19-T2 — publicar

Necesitas la CLI de Azure (`az`) y una suscripción Azure for Students.

Restricciones de la suscripción de estudiante de la UNMSM:

- **Regiones permitidas:** solo `southcentralus`, `northcentralus`,
  `canadacentral`, `westus` y `chilecentral` (política «Allowed resource
  deployment regions»). East US falla.
- **MFA para escribir:** las lecturas funcionan con el `az login` normal, pero
  crear recursos pide el segundo factor. Si `az` responde `AADSTS50076`, ejecuta
  el `az login --tenant … --claims-challenge …` que imprime el error.
- La primera vez hay que registrar el proveedor:
  `az provider register --namespace Microsoft.ApiManagement --wait`.

1. Inicia sesión y crea el grupo de recursos:

   ```bash
   az login
   az group create --name g7-seguridad --location southcentralus
   ```

2. Valida la plantilla antes de desplegar. Si falla, corrige aquí y deja el
   cambio en el PR:

   ```bash
   az bicep build --file infra/api-management/main.bicep --stdout > /dev/null
   az deployment group what-if --resource-group g7-seguridad \
     --template-file infra/api-management/main.bicep \
     --parameters nombre=g7-seguridad-apim correoPublicador=<tu correo> ubicacion=southcentralus
   ```

3. Despliega. Crear la instancia tarda varios minutos:

   ```bash
   az deployment group create --resource-group g7-seguridad \
     --template-file infra/api-management/main.bicep \
     --parameters nombre=g7-seguridad-apim correoPublicador=<tu correo> ubicacion=southcentralus \
     --query properties.outputs.urlPasarela.value --output tsv
   ```

   El comando imprime la URL de la pasarela. Si el nombre ya existe en Azure,
   elige otro.

4. Lee la clave de suscripción y guárdala solo en tu sesión. Al asignarla con
   `$(…)`, la clave no queda en el historial de la terminal:

   ```bash
   export G7_PASARELA_URL=<URL del paso 3>
   export G7_PASARELA_CLAVE=$(az rest --method post --query primaryKey --output tsv --url \
     "https://management.azure.com/subscriptions/<id de suscripción>/resourceGroups/g7-seguridad/providers/Microsoft.ApiManagement/service/g7-seguridad-apim/subscriptions/g7-demostracion-h5/listSecrets?api-version=2022-08-01")
   ```

**Aceptación de T2:** las rutas responden igual por la pasarela que de forma
directa. Lo comprueba la primera tabla de `probar_pasarela.py`.

## FEAT-19-T3 — seguridad, límite y monitoreo

1. Ejecuta la comprobación. Tarda algo más de un minuto, porque espera una
   ventana limpia antes de la ráfaga. Usa la clave de demostración, no la de un
   módulo: la ráfaga gasta su minuto de límite.

   ```bash
   python infra/api-management/probar_pasarela.py
   ```

   Debe terminar con código 0:
   - rutas iguales y `401` sin clave;
   - la petición previa de CORS desde la SPA de G7 responde `2xx` y permite su
     origen, `POST` y las cabeceras `Content-Type` y `Ocp-Apim-Subscription-Key`;
     la de otro origen no recibe permiso;
   - dentro de la cuota, las 10 primeras peticiones de la ventana responden `200`;
   - de 320 peticiones, entre 240 y 375 con `200` (80 % de la cuota, por el
     contador aproximado que se explica abajo) y el resto con `429`, todas con
     `Retry-After`. Una cuota menor, como la de 30/min de H5, hace fallar la
     prueba aunque responda `429`. La ráfaga va en paralelo para que quepa en el
     minuto.

   En el plan Consumption el contador de `rate-limit` es aproximado: el 10-nov,
   con límite de 30, cortó en la petición 27. Microsoft advierte que, por la
   arquitectura distribuida de la pasarela, el límite nunca es del todo exacto.
   El 10-dic, con 300, cortó en 264. Por eso la prueba acepta desde el 80 % de
   la cuota (`--tolerancia 0.8`), pero no un límite muy distinto: con la
   política de 30/min se aceptaron 38 y la prueba falla.

2. Abre el recurso en el portal de Azure, sección **Métricas**, métrica
   **Requests**, y divide por código de respuesta. Debe verse el tráfico de la
   prueba, con los `429`. Captura esa pantalla.

3. Copia la salida del guion y la captura a `docs/evidencia/h5/FEAT-19.md` del
   repo de documentación. Anota la fecha, la versión desplegada del backend y el
   nivel de evidencia («propia desplegada»). **No copies la clave.**

4. Al terminar: `unset G7_PASARELA_CLAVE`.

## Módulos por la pasarela (H6)

El profesor pidió que la integración con los demás módulos sea real. La
pasarela pasa de demostración a entrada recomendada, sin quitar la directa.

### Qué cambia para un módulo

| Antes | Por la pasarela |
|---|---|
| `https://g7-auth-service.onrender.com/api/v1` | `https://g7-seguridad-apim.azure-api.net/seguridad/v1` |
| Sin cabecera extra | `Ocp-Apim-Subscription-Key: <clave del módulo>` en cada petición |

Nada más: rutas, cuerpos, tokens, scopes y el `iss` de los tokens son los
mismos. Si validan tokens con JWKS, también leen el JWKS por la pasarela (o
directo; las claves son las mismas). La pasarela publica solo las 19
operaciones de integración, sesión, y registro y recuperación de clientes (`openapi-apim.json`); las de
administración siguen solo en la URL directa.

### Reglas

- **Una clave por cliente técnico**, con el mismo nombre que su `client_id`
  (`modulo-marketplace`, `modulo-ventas`, …). Así Azure Monitor muestra el
  tráfico de cada módulo por separado.
- **La clave no es un secreto fuerte.** Identifica al módulo ante la pasarela;
  la seguridad sigue en el token, el scope y el permiso, que valida el backend.
  Va en variables de entorno del servidor del módulo, no en el repositorio. Si
  un módulo la pone en su frontend, queda visible en el navegador y se acepta
  así; si se filtra, se regenera.
- **Límite: 300 peticiones por minuto por módulo.** La 301 recibe `429` con
  `Retry-After`; el módulo debe esperar ese tiempo y reintentar.
- **Respaldo:** si la pasarela responde `5xx` o no responde, el módulo puede
  volver a la URL directa cambiando solo la URL base y quitando la cabecera.
  Conviene dejar las dos URL en configuración.
- **CORS:** solo para módulos que llamen desde el navegador. Hoy está acordado
  solo el origen de la SPA de G7. Un origen nuevo se agrega en
  `politica-api.xml` **y** en `G7_CORS_ORIGENES` de Render: el backend también
  revisa el origen. Las llamadas de servidor a servidor no usan CORS.

### Crear las suscripciones y entregar las claves

`main.bicep` crea una suscripción por cada nombre del parámetro `modulos`.
Para aplicar el cambio sobre la instancia existente basta con repetir el paso 3
de T2 (el despliegue es idempotente: actualiza la política y agrega las
suscripciones que falten).

Para leer la clave de un módulo:

```bash
az rest --method post --query primaryKey --output tsv --url \
  "https://management.azure.com/subscriptions/<id de suscripción>/resourceGroups/g7-seguridad/providers/Microsoft.ApiManagement/service/g7-seguridad-apim/subscriptions/modulo-marketplace/listSecrets?api-version=2022-08-01"
```

Se entrega al líder del módulo por canal privado, nunca en un issue ni en la
evidencia. Para revocarla, `regenerarPrimaryKey` sobre la misma suscripción.

### Costo y crédito

La pasarela depende de la suscripción Azure for Students de Sergio:

- **Llamadas:** el plan Consumption incluye un millón de llamadas al mes sin
  costo por suscripción de Azure. Al 2-dic-2026 el gasto del mes del grupo
  `g7-seguridad` era 0 USD. Seis módulos con tráfico de clase no se acercan al
  millón: haría falta un promedio de unas 23 llamadas por minuto, día y noche,
  todo el mes.
- **Crédito:** Azure for Students da 100 USD por 12 meses y no cobra a
  tarjeta: si el crédito se acaba, Azure deshabilita los recursos, no factura.
  Por eso existe el respaldo directo.
- **Application Insights** (`g7-seguridad-insights`, sobre el workspace
  `g7-seguridad-logs`) recibe el 100 % de las peticiones de la pasarela. Los
  primeros 5 GB al mes son gratis y el workspace tiene un tope diario de
  0,15 GB, así que no puede cobrar. No agregar otros recursos de pago al grupo.
  Panel y consultas: `observabilidad/README.md`.
- **Vigilancia:** revisar una vez por semana el gasto del grupo:

  ```bash
  az rest --method post --url "https://management.azure.com/subscriptions/<id de suscripción>/providers/Microsoft.CostManagement/query?api-version=2023-11-01" \
    --body '{"type":"ActualCost","timeframe":"MonthToDate","dataset":{"granularity":"None","aggregation":{"c":{"name":"PreTaxCost","function":"Sum"}},"grouping":[{"type":"Dimension","name":"ResourceGroupName"}]}}' \
    --query properties.rows
  ```

  El saldo del crédito se ve en el portal, en **Education → Overview**.
- **Un solo dueño:** solo la cuenta de Sergio administra la instancia y escribir
  pide MFA. Si Sergio no está disponible, los módulos usan la URL directa.

## Apagar o borrar

La pasarela no tiene costo fijo. Antes de borrarla, avisar a los módulos para
que vuelvan a la URL directa. Para quitarla del todo, con lo que la URL de la
pasarela deja de responder y la directa sigue igual:

```bash
az group delete --name g7-seguridad --yes
```

## Si algo no sale

| Problema | Qué hacer |
|---|---|
| La cuenta no califica para Azure for Students | Plan B del ADR-010: AWS API Gateway. Se reutilizan `openapi-apim.json` y `probar_pasarela.py`; cambia la cabecera de la clave a `x-api-key` |
| La importación rechaza `openapi-apim.json` | Revisa el mensaje; el archivo es OpenAPI 3.0.3 y pasa `openapi-spec-validator` |
| El plan Consumption no está en la región | Usa otra región en `az group create` |
| Las métricas no muestran las peticiones | Activa Application Insights en la instancia y repite la prueba |
| La primera petición tarda mucho | Render en plan gratuito se duerme; el guion ya lo despierta antes de medir |

## Cuando cambie el contrato

Si el contrato añade o renombra una ruta de integración, actualiza
`RUTAS_PUBLICADAS` y regenera:

```bash
python infra/api-management/generar_openapi_apim.py \
  ../Modulo-de-Seguridad/specs/contrato-api/openapi.yaml infra/api-management/openapi-apim.json
```
