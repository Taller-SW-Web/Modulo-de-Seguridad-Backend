"""Publica en Azure el panel de uso de la pasarela y las consultas guardadas (FEAT-19, H6).

Lee los archivos *.kql de esta carpeta y crea o actualiza:

1. Un workbook «G7 — Uso de la pasarela por módulo» sobre el Application Insights
   de la pasarela: una sección por consulta, con selector de periodo.
2. Un paquete de consultas «g7-seguridad-consultas»: las mismas consultas aparecen
   en Logs → Queries del Application Insights, listas para ejecutar.

Ninguno de los dos tiene costo. Volver a ejecutarlo actualiza lo mismo (los
identificadores son fijos), no duplica.

Uso (necesita `az login` con la cuenta dueña de la suscripción):
    python infra/api-management/observabilidad/publicar_panel.py

Cada archivo .kql empieza con tres comentarios:
    // titulo: ...
    // descripcion: ...
    // grafico: table | timechart | barchart | tiles
y filtra con `| where timestamp > ago(7d)`. En el workbook ese filtro pasa a ser
el selector de periodo y `bin(timestamp, 1h)` se ajusta al periodo elegido.
"""
import json
import os
import pathlib
import subprocess
import sys
import tempfile
import uuid

GRUPO = 'g7-seguridad'
INSIGHTS = 'g7-seguridad-insights'
PAQUETE = 'g7-seguridad-consultas'
NOMBRE_PANEL = 'G7 — Uso de la pasarela por módulo'
SEMILLA = uuid.UUID('6f1c2a52-7f0e-4c58-9a51-1d6b3c0e7a10')  # identificadores fijos
CARPETA = pathlib.Path(__file__).parent


def az(*argumentos):
    """Ejecuta la CLI de Azure y devuelve su salida JSON."""
    # La CLI de Azure es Python: sin esto, en Windows escribe en cp1252 y rompe las tildes.
    entorno = {**os.environ, 'PYTHONIOENCODING': 'utf-8', 'PYTHONUTF8': '1'}
    resultado = subprocess.run(['az', *argumentos, '--output', 'json'], capture_output=True,
                               text=True, encoding='utf-8', errors='replace', env=entorno,
                               shell=sys.platform == 'win32')
    if resultado.returncode != 0:
        sys.exit(resultado.stderr.strip())
    return json.loads(resultado.stdout) if resultado.stdout.strip() else None


def poner(url, cuerpo):
    """PUT a la API de Azure Resource Manager con el cuerpo en un archivo temporal."""
    with tempfile.NamedTemporaryFile('w', suffix='.json', delete=False, encoding='utf-8') as archivo:
        json.dump(cuerpo, archivo, ensure_ascii=False)
    try:
        return az('rest', '--method', 'put', '--url', url, '--body', '@' + archivo.name)
    finally:
        pathlib.Path(archivo.name).unlink()


def leer_consultas():
    consultas = []
    for ruta in sorted(CARPETA.glob('*.kql')):
        lineas = ruta.read_text(encoding='utf-8').splitlines()
        cabecera = {}
        for linea in lineas[:3]:
            clave, _, valor = linea.removeprefix('//').strip().partition(':')
            cabecera[clave.strip()] = valor.strip()
        consultas.append({
            'id': ruta.stem,
            'titulo': cabecera['titulo'],
            'descripcion': cabecera['descripcion'],
            'grafico': cabecera['grafico'],
            'cuerpo': '\n'.join(lineas[3:]).strip(),
        })
    return consultas


def para_workbook(cuerpo):
    return (cuerpo.replace('> ago(7d)', '{TimeRange}')
            .replace('bin(timestamp, 1h)', 'bin(timestamp, {TimeRange:grain})'))


def seccion(consulta, recurso):
    contenido = {
        'version': 'KqlItem/1.0',
        'query': para_workbook(consulta['cuerpo']),
        'size': 0,
        'noDataMessage': 'Sin peticiones en el periodo elegido.',
        'queryType': 0,
        'resourceType': 'microsoft.insights/components',
        'crossComponentResources': [recurso],
        'visualization': consulta['grafico'],
    }
    if consulta['grafico'] == 'tiles':
        contenido['tileSettings'] = {
            'titleContent': {'columnMatch': 'Indicador'},
            'leftContent': {'columnMatch': 'Valor', 'formatter': 1},
            'showBorder': True,
        }
    if consulta['grafico'] == 'table':
        contenido['gridSettings'] = {'filter': True}
    return [
        {'type': 1, 'name': 'texto-' + consulta['id'],
         'content': {'json': f"### {consulta['titulo']}\n{consulta['descripcion']}"}},
        {'type': 3, 'name': 'consulta-' + consulta['id'], 'content': contenido},
    ]


def panel(consultas, recurso):
    elementos = [
        {'type': 1, 'name': 'encabezado', 'content': {'json': (
            '## G7 Seguridad — uso de la pasarela de API Management\n'
            'Cada módulo llama con su propia clave de suscripción, cuyo nombre es su `client_id`. '
            'Los datos salen de Application Insights, que recibe el 100 % de las peticiones '
            'de la pasarela. Generado desde `infra/api-management/observabilidad/` del backend.')}},
        {'type': 9, 'name': 'parametros', 'content': {
            'version': 'KqlParameterItem/1.0',
            'parameters': [{
                'id': str(uuid.uuid5(SEMILLA, 'TimeRange')),
                'version': 'KqlParameterItem/1.0',
                'name': 'TimeRange',
                'label': 'Periodo',
                'type': 4,
                'isRequired': True,
                'value': {'durationMs': 604800000},
                'typeSettings': {
                    'selectableValues': [{'durationMs': ms} for ms in
                                         (3600000, 14400000, 86400000, 604800000, 2592000000)],
                    'allowCustom': True,
                },
            }],
            'style': 'pills',
            'queryType': 0,
            'resourceType': 'microsoft.insights/components',
        }},
    ]
    for consulta in consultas:
        elementos.extend(seccion(consulta, recurso))
    return {'version': 'Notebook/1.0', 'items': elementos, 'fallbackResourceIds': [recurso]}


def main():
    sys.stdout.reconfigure(encoding='utf-8')
    consultas = leer_consultas()
    insights = az('monitor', 'app-insights', 'component', 'show',
                  '--resource-group', GRUPO, '--app', INSIGHTS)
    recurso, ubicacion = insights['id'], insights['location']
    base = recurso.split('/providers/')[0]

    id_panel = uuid.uuid5(SEMILLA, 'panel')
    poner(f'https://management.azure.com{base}/providers/Microsoft.Insights/workbooks/{id_panel}'
          '?api-version=2022-04-01', {
              'location': ubicacion,
              'kind': 'shared',
              'properties': {
                  'displayName': NOMBRE_PANEL,
                  'category': 'workbook',
                  'sourceId': recurso.lower(),
                  'serializedData': json.dumps(panel(consultas, recurso), ensure_ascii=False),
              },
          })
    print(f'Panel: https://portal.azure.com/#resource{base}/providers/Microsoft.Insights/workbooks/{id_panel}/workbook')

    url_paquete = f'https://management.azure.com{base}/providers/Microsoft.OperationalInsights/queryPacks/{PAQUETE}'
    poner(url_paquete + '?api-version=2019-09-01', {'location': ubicacion, 'properties': {}})
    for consulta in consultas:
        poner(f"{url_paquete}/queries/{uuid.uuid5(SEMILLA, consulta['id'])}?api-version=2019-09-01", {
            'properties': {
                'displayName': f"G7 pasarela · {consulta['titulo']}",
                'description': consulta['descripcion'],
                'body': consulta['cuerpo'],
                'related': {'categories': ['applications'],
                            'resourceTypes': ['microsoft.insights/components']},
                'tags': {'labels': ['G7 pasarela']},
            },
        })
    print(f'Consultas guardadas: {len(consultas)} en el paquete {PAQUETE} '
          f'(Logs → Queries → filtro «G7 pasarela»).')


if __name__ == '__main__':
    main()
