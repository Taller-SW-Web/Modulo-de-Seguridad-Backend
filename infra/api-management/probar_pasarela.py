"""Comprueba la pasarela de API Management y escribe la tabla de evidencia (FEAT-19).

Hace cuatro comprobaciones y nunca imprime la clave de suscripción:

1. Equivalencia: las rutas públicas responden igual por la pasarela que directo.
2. Acceso: sin clave de suscripción, la pasarela rechaza la petición.
3. CORS: la petición previa del navegador desde la SPA de G7 responde 2xx sin clave
   y permite el origen, el método y las cabeceras pedidas; la de un origen no
   acordado no recibe permiso.
4. Límite: dentro de la cuota la pasarela acepta las peticiones, y una ráfaga por
   encima de 300 peticiones por minuto recibe 429 con Retry-After.

Variables de entorno:
    G7_PASARELA_URL    URL de la API en la pasarela, sin barra final (obligatoria)
    G7_PASARELA_CLAVE  clave de suscripción (obligatoria)
    G7_DIRECTA_URL     por defecto https://g7-auth-service.onrender.com/api/v1

Uso:
    python infra/api-management/probar_pasarela.py [--rafaga 320] [--limite 300] [--dentro 10]

Solo usa la biblioteca estándar. Devuelve 0 si las cuatro comprobaciones pasan.
"""
import argparse
import json
import math
import os
import sys
import time
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone

CABECERA_CLAVE = 'Ocp-Apim-Subscription-Key'
UUID_INEXISTENTE = '00000000-0000-4000-8000-000000000000'
ORIGEN_ACORDADO = 'https://g7-seguridad-spa.onrender.com'
ORIGEN_AJENO = 'https://origen-no-acordado.example'
METODO_PEDIDO = 'POST'
CABECERAS_PEDIDAS = ('content-type', 'ocp-apim-subscription-key')

# (método, ruta, estado esperado). Ninguna necesita credenciales de G7.
RUTAS_EQUIVALENCIA = [
    ('GET', '/auth/.well-known/jwks.json', 200),
    ('GET', '/auth/.well-known/openid-configuration', 200),
    ('GET', f'/usuarios/{UUID_INEXISTENTE}', 401),
    ('GET', '/roles', 401),
]


def pedir(metodo, url, cabeceras=None):
    """Devuelve (estado, cabeceras, cuerpo). Un error HTTP no lanza excepción."""
    peticion = urllib.request.Request(url, method=metodo, headers=cabeceras or {})
    try:
        with urllib.request.urlopen(peticion, timeout=90) as respuesta:
            return respuesta.status, dict(respuesta.headers), respuesta.read()
    except urllib.error.HTTPError as error:
        return error.code, dict(error.headers), error.read()


def resumen(cuerpo):
    """Lo comparable de una respuesta: los kid de un JWKS o el code de un problema."""
    try:
        datos = json.loads(cuerpo)
    except ValueError:
        return 'no es JSON'
    if isinstance(datos, dict) and 'keys' in datos:
        return 'kid: ' + ', '.join(sorted(clave.get('kid', '?')[:8] for clave in datos['keys']))
    if isinstance(datos, dict) and 'code' in datos:
        return 'code: ' + str(datos['code'])
    if isinstance(datos, dict) and 'issuer' in datos:
        return 'issuer: ' + str(datos['issuer'])
    return 'JSON'


def equivalencia(directa, pasarela, clave):
    filas, correcto = [], True
    for metodo, ruta, esperado in RUTAS_EQUIVALENCIA:
        estado_d, _, cuerpo_d = pedir(metodo, directa + ruta)
        estado_p, _, cuerpo_p = pedir(metodo, pasarela + ruta, {CABECERA_CLAVE: clave})
        igual = estado_d == estado_p == esperado and resumen(cuerpo_d) == resumen(cuerpo_p)
        correcto = correcto and igual
        filas.append(f'| `{metodo} {ruta}` | {estado_d} · {resumen(cuerpo_d)} | '
                     f'{estado_p} · {resumen(cuerpo_p)} | {"Igual" if igual else "DISTINTO"} |')
    return filas, correcto


def acceso(pasarela):
    estado, _, _ = pedir('GET', pasarela + '/auth/.well-known/jwks.json')
    return estado, estado == 401


def lista(valor):
    """Una cabecera de lista CORS en minúsculas, sin espacios."""
    return {parte.strip().lower() for parte in (valor or '').split(',') if parte.strip()}


def previa(pasarela, origen):
    """Petición previa de CORS, como la envía el navegador: sin clave de suscripción."""
    estado, cabeceras, _ = pedir('OPTIONS', pasarela + '/auth/login', {
        'Origin': origen,
        'Access-Control-Request-Method': METODO_PEDIDO,
        'Access-Control-Request-Headers': ','.join(CABECERAS_PEDIDAS),
    })
    cabeceras = {k.lower(): v for k, v in cabeceras.items()}
    return {
        'estado': estado,
        'origen': cabeceras.get('access-control-allow-origin'),
        'metodos': lista(cabeceras.get('access-control-allow-methods')),
        'cabeceras': lista(cabeceras.get('access-control-allow-headers')),
    }


def cors(pasarela):
    """La SPA recibe 2xx con su origen, el método y las cabeceras; el origen ajeno, nada."""
    acordado = previa(pasarela, ORIGEN_ACORDADO)
    ajeno = previa(pasarela, ORIGEN_AJENO)
    acordado['metodo_ok'] = METODO_PEDIDO.lower() in acordado['metodos'] or '*' in acordado['metodos']
    acordado['cabeceras_ok'] = '*' in acordado['cabeceras'] or set(CABECERAS_PEDIDAS) <= acordado['cabeceras']
    correcto = (200 <= acordado['estado'] < 300
                and acordado['origen'] == ORIGEN_ACORDADO
                and acordado['metodo_ok'] and acordado['cabeceras_ok']
                and ajeno['origen'] not in (ORIGEN_AJENO, '*'))
    return acordado, ajeno, correcto


def limite(pasarela, clave, rafaga, maximo, dentro, tolerancia):
    """En una ventana limpia: primero `dentro` peticiones seguidas, que deben responder 200;
    luego el resto de la ráfaga en paralelo, para que quepa en un minuto y supere la cuota.

    El contador del plan Consumption es aproximado (Microsoft lo advierte): se aceptan
    entre `tolerancia` y 1/`tolerancia` veces la cuota. Así una cuota mucho menor, como
    la de 30/min de H5, hace fallar la prueba aunque responda 429."""
    time.sleep(61)
    url = pasarela + '/auth/.well-known/openid-configuration'
    cabeceras = {CABECERA_CLAVE: clave}
    iniciales = [pedir('GET', url, cabeceras) for _ in range(dentro)]
    with ThreadPoolExecutor(max_workers=20) as hilos:
        resto = list(hilos.map(lambda _: pedir('GET', url, cabeceras), range(rafaga - dentro)))
    respuestas = iniciales + resto
    estados = [estado for estado, _, _ in respuestas]
    dentro_ok = all(estado == 200 for estado, _, _ in iniciales)
    reintentos = [{k.lower(): v for k, v in cab.items()}.get('retry-after')
                  for estado, cab, _ in respuestas if estado == 429]
    reintento = reintentos[0] if reintentos else None
    con_reintento = bool(reintentos) and all(valor and valor.strip().isdigit() for valor in reintentos)
    aceptadas, rechazadas = estados.count(200), estados.count(429)
    primera = estados.index(429) + 1 if 429 in estados else None
    minimo, tope = math.ceil(maximo * tolerancia), math.floor(maximo / tolerancia)
    en_cuota = minimo <= aceptadas <= tope
    correcto = (dentro_ok and rechazadas > 0 and con_reintento and en_cuota
                and aceptadas + rechazadas == rafaga)
    return {'dentro': dentro, 'dentro_ok': dentro_ok, 'aceptadas': aceptadas, 'rechazadas': rechazadas,
            'primera': primera, 'reintento': reintento, 'con_reintento': con_reintento,
            'minimo': minimo, 'tope': tope, 'en_cuota': en_cuota}, correcto


def main():
    analizador = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    analizador.add_argument('--rafaga', type=int, default=320, help='peticiones de la prueba de límite')
    analizador.add_argument('--limite', type=int, default=300, help='peticiones por minuto de la política')
    analizador.add_argument('--tolerancia', type=float, default=0.8,
                            help='fracción mínima de la cuota que debe aceptarse (contador aproximado)')
    analizador.add_argument('--dentro', type=int, default=10,
                            help='peticiones seguidas al inicio de la ventana que deben responder 200')
    opciones = analizador.parse_args()
    if not 0 < opciones.dentro < opciones.limite < opciones.rafaga:
        print('Se necesita 0 < --dentro < --limite < --rafaga.', file=sys.stderr)
        return 2
    if not 0 < opciones.tolerancia <= 1:
        print('--tolerancia debe estar entre 0 y 1.', file=sys.stderr)
        return 2
    pasarela = os.environ.get('G7_PASARELA_URL', '').rstrip('/')
    clave = os.environ.get('G7_PASARELA_CLAVE', '')
    directa = os.environ.get('G7_DIRECTA_URL', 'https://g7-auth-service.onrender.com/api/v1').rstrip('/')
    if not pasarela or not clave:
        print('Faltan G7_PASARELA_URL o G7_PASARELA_CLAVE.', file=sys.stderr)
        return 2

    # Despierta el servicio de Render antes de comparar tiempos y estados.
    pedir('GET', directa + '/auth/.well-known/jwks.json')
    # Si una corrida anterior agotó la cuota de la clave, espera a que se renueve.
    estado, cabeceras, _ = pedir('GET', pasarela + '/auth/.well-known/jwks.json', {CABECERA_CLAVE: clave})
    if estado == 429:
        espera = {k.lower(): v for k, v in cabeceras.items()}.get('retry-after', '60')
        time.sleep(int(espera) + 1 if espera.strip().isdigit() else 61)

    filas, igual = equivalencia(directa, pasarela, clave)
    estado_sin_clave, protegido = acceso(pasarela)
    acordado, ajeno, cors_correcto = cors(pasarela)
    cuota, limitado = limite(pasarela, clave, opciones.rafaga, opciones.limite, opciones.dentro,
                             opciones.tolerancia)

    print(f'Fecha (UTC): {datetime.now(timezone.utc):%Y-%m-%d %H:%M}')
    print(f'Directa: {directa}')
    print(f'Pasarela: {pasarela}')
    print()
    print('| Petición | Directa | Por la pasarela | Resultado |')
    print('|---|---|---|---|')
    print('\n'.join(filas))
    print()
    print('| Comprobación | Resultado |')
    print('|---|---|')
    print(f'| Sin clave de suscripción | {estado_sin_clave} ({"rechazada" if protegido else "NO RECHAZADA"}) |')
    print(f'| CORS desde la SPA de G7, sin clave | {acordado["estado"]}, permite `{acordado["origen"]}` |')
    print(f'| CORS: método `{METODO_PEDIDO}` permitido | {"sí" if acordado["metodo_ok"] else "NO"} |')
    print(f'| CORS: cabeceras `{", ".join(CABECERAS_PEDIDAS)}` permitidas | '
          f'{"sí" if acordado["cabeceras_ok"] else "NO"} |')
    print(f'| CORS desde un origen no acordado | {ajeno["estado"]}, permite `{ajeno["origen"]}` |')
    print(f'| Dentro de la cuota: {cuota["dentro"]} peticiones seguidas | '
          f'{"todas con 200" if cuota["dentro_ok"] else "ALGUNA SIN 200"} |')
    print(f'| Ráfaga de {opciones.rafaga} peticiones | {cuota["aceptadas"]} con 200 y {cuota["rechazadas"]} con 429 |')
    print(f'| Cuota de {opciones.limite}/min (se aceptan {cuota["minimo"]} a {cuota["tope"]} con 200) | '
          f'{"cumple" if cuota["en_cuota"] else "NO CUMPLE"} |')
    print(f'| Primera petición rechazada | {cuota["primera"] if cuota["primera"] else "ninguna"} |')
    print(f'| `Retry-After` en los 429 | {cuota["reintento"] if cuota["con_reintento"] else "FALTA"} |')
    return 0 if igual and protegido and cors_correcto and limitado else 1


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8')  # la tabla se pega en la evidencia
    sys.stderr.reconfigure(encoding='utf-8')
    sys.exit(main())
