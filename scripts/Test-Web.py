"""Prueba HTTP local con PostgreSQL. Requiere Python 3, psql y el JAR web compilado."""
import base64
import hashlib
from datetime import date, timedelta
from io import BytesIO
from zipfile import ZipFile
import os
import re
import secrets
import socket
import subprocess
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
from http.cookiejar import CookieJar
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
URL = os.environ["DB_URL"].removeprefix("jdbc:")
USER = os.environ["DB_USER"]
SCHEMA = "web_prueba_" + secrets.token_hex(8)
PASSWORD = "WebPrueba-" + secrets.token_hex(10)
SQL_ENV = dict(os.environ, PGPASSWORD=os.environ.get("DB_PASSWORD", ""))
JAR = ROOT / "target/monitoreo-precios-0.2.0-web.jar"


def sql(query, schema=SCHEMA):
    env = dict(SQL_ENV, PGOPTIONS=f"-c search_path={schema}")
    return subprocess.run(
        ["psql", "-X", "-qAt", "-v", "ON_ERROR_STOP=1", "-d", URL, "-U", USER],
        input=query, env=env, encoding="utf-8", capture_output=True, check=True,
    ).stdout.strip()


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


class Browser:
    def __init__(self, base):
        self.base = base
        self.opener = urllib.request.build_opener(NoRedirect(), urllib.request.HTTPCookieProcessor(CookieJar()))

    def request(self, path, fields=None, expected=200, binary=False):
        payload = urllib.parse.urlencode(fields, doseq=True).encode() if fields is not None else None
        try:
            response = self.opener.open(self.base + path, payload, timeout=28)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            body = response.read()
            if not binary:
                body = body.decode("utf-8")
            assert response.code == expected, (path, response.code, expected, body[:800])
            return response.headers, body

    def csrf(self, path):
        _, body = self.request(path)
        return re.search(r'name="_csrf"\s+value="([^"]+)"', body).group(1)

    def login(self, username):
        headers, _ = self.request("/login", {
            "username": username, "password": PASSWORD, "_csrf": self.csrf("/login"),
        }, 302)
        assert headers["Location"].endswith("/")

    def post(self, path, page, fields, expected=302):
        return self.request(path, dict(fields, _csrf=self.csrf(page)), expected)


def verify(base):
    visitor = Browser(base)
    assert visitor.request("/productos", expected=302)[0]["Location"].endswith("/login")
    visitor.request("/health/ready")
    visitor.login("admin")

    for page, marker in {
        "/": 'id="dashboard-distribucion"', "/productos": 'id="ficha-producto"',
        "/fuentes": 'id="ficha-fuente"', "/monitoreo": 'id="monitoreo-producto"',
        "/usuarios": "Crear usuario", "/roles": "Crear rol", "/infraestructura": "Estado técnico",
        "/alertas": "Últimas alertas", "/reportes": "Comparación competitiva y márgenes",
    }.items():
        _, body = visitor.request(page)
        assert marker in body and 'id="navegacion-inferior"' in body, page
        assert 'id="nav-plaza-vea"' not in body, page
    visitor.request("/js/dashboard-chart.js")
    visitor.request("/js/panel-dialog.js")
    visitor.request("/css/comercial/estilos.css")
    visitor.request("/productos", {"id": "0"}, expected=403)

    product = dict(id=0, code="WEB-1", name="Leche & cacao", brand="Marca", model="Entera",
                   presentation="Caja", capacity="1 L", category="Lácteos", keywords="cacao, leche",
                   cost="5.25", price="8.50", active="true")
    visitor.post("/productos", "/productos", product)
    assert "Leche &amp; cacao" in visitor.request("/productos?q=cacao")[1]
    assert "No se encontraron productos" in visitor.request("/productos?q=ninguno")[1]
    visitor.post("/productos", "/productos", dict(product, code="WEB-INVALIDO", cost="-1"))
    _, invalid_product = visitor.request("/productos?edit=0")
    assert "Ingresa importes positivos" in invalid_product and "WEB-INVALIDO" in invalid_product
    assert not re.search(r'<details id="importar-plaza-vea"[^>]*\bopen\b', invalid_product)
    product_id = sql("SELECT id FROM producto WHERE codigo='WEB-1';")
    product.update(id=product_id, price="9.00")
    visitor.post("/productos", f"/productos?edit={product_id}", product)
    assert sql("SELECT precio FROM producto WHERE codigo='WEB-1';") == "9.00"
    visitor.post("/productos", "/productos", dict(product, id=0))
    assert "Ya existe un producto con ese código" in visitor.request("/productos?edit=0")[1]

    limited = Browser(base)
    limited.login("limitado")
    assert "Módulos disponibles" in limited.request("/")[1]
    assert 'id="nav-fuentes"' not in limited.request("/productos")[1]
    limited.request("/fuentes", expected=403)
    limited.request("/alertas", expected=403)
    limited.request("/reportes", expected=403)
    limited.post("/fuentes", "/productos", {"id": 0}, 403)
    limited.post("/productos", "/productos", product, 403)
    limited.post("/productos", "/productos", dict(product, id=0, code="WEB-2"))
    assert sql("SELECT count(*) FROM producto WHERE codigo='WEB-2' AND activo;") == "1"

    visitor.post("/productos/plaza-vea", "/productos", {"url": "https://example.invalid/ficha/p"})
    _, invalid_import = visitor.request("/productos")
    assert "No se pudo leer el precio" in invalid_import and "example.invalid/ficha/p" in invalid_import
    assert re.search(r'<details id="importar-plaza-vea"[^>]*\bopen\b', invalid_import)
    assert not re.search(r'<details id="ficha-producto"[^>]*\bopen\b', invalid_import)
    visitor.post("/productos/plaza-vea/confirmar", "/productos", dict(product, id=0, token="ausente", condition="Prueba"))
    assert "La captura cambió o ya fue guardada" in visitor.request("/productos")[1]

    source = dict(id=0, name="Tienda de prueba", url="https://example.org", strategy="AUTO",
                  interval=60, validity=24, active="true")
    visitor.post("/fuentes", "/fuentes", dict(source, strategy="CSS", titleSelector="x[", priceSelector=".precio"))
    _, invalid_source = visitor.request("/fuentes?edit=0")
    assert "Revisa la sintaxis de los selectores CSS" in invalid_source and "x[" in invalid_source
    visitor.post("/fuentes", "/fuentes", source)
    source_id = sql("SELECT id FROM fuente WHERE url='https://example.org';")
    visitor.post("/fuentes", f"/fuentes?edit={source_id}", dict(source, id=source_id, interval=75))
    assert sql(f"SELECT intervalo FROM fuente WHERE id={source_id};") == "75"

    # Inserta una referencia controlada. El analizador de Plaza Vea y su guardado tienen
    # cobertura adicional en PlazaVeaImporterTest y StoreIntegrationTest.
    sql(f"""
        INSERT INTO fuente(nombre,url,selector_titulo,selector_precio,estrategia)
        VALUES ('Plaza Vea','https://www.plazavea.com.pe','','','VTEX');
        INSERT INTO producto_fuente(producto_id,fuente_id,url,condicion,es_referencia)
        SELECT {product_id},id,url || '/ficha/p','Normal',TRUE FROM fuente WHERE nombre='Plaza Vea';
        INSERT INTO producto_referencia(producto_id,fuente_id,usuario_id,url,titulo,precio,capturado_en,evidencia,atributos)
        SELECT {product_id}, f.id, u.id, f.url || '/ficha/p','Leche',9,CURRENT_TIMESTAMP,'Ficha controlada','{{}}'
        FROM fuente f CROSS JOIN usuario u WHERE f.nombre='Plaza Vea' AND u.nombre_usuario='admin';
    """)
    visitor.post("/monitoreo", "/monitoreo", dict(productId=product_id, sources=[source_id], scheduled="true"))
    analyst = Browser(base)
    analyst.login("analista")
    for route in ("/", "/productos", "/alertas", "/reportes"):
        analyst.request(route)
    assert 'id="ficha-fuente"' not in analyst.request("/fuentes")[1]
    _, analyst_monitor = analyst.request(f"/monitoreo?productId={product_id}")
    assert "cada 75 min" in analyst_monitor and "Guardar configuración" not in analyst_monitor
    analyst.post("/fuentes", "/productos", source, 403)
    analyst.post("/monitoreo", "/productos", dict(productId=product_id, minutes=90), 403)
    analyst.request("/usuarios", expected=403)
    analyst.request("/roles", expected=403)
    _, monitor = visitor.request(f"/monitoreo?productId={product_id}")
    assert "Configuración guardada" in monitor and "Tienda de prueba" in monitor
    assert 'name="minutes"' not in monitor and "cada 75 min" in monitor
    assert sql(f"SELECT programado::text FROM producto_monitoreo WHERE producto_id={product_id};") == "true"

    sql(f"""
        INSERT INTO ejecucion(producto_id,fuente_id,estado) VALUES ({product_id},{source_id},'OK');
        INSERT INTO resultado(ejecucion_id,titulo,precio,url,condicion)
        SELECT id,'Leche',7.50,'https://example.org/leche','Normal' FROM ejecucion;
        INSERT INTO historico_precio(resultado_id,producto_id,fuente_id,precio,fecha,url)
        SELECT id,{product_id},{source_id},precio,fecha,url FROM resultado;
        INSERT INTO comparacion(resultado_id,costo,propio,externo,diferencia,utilidad_actual,
                               utilidad_simulada,margen_actual,margen_simulado,alerta)
        SELECT id,5.25,9,7.50,-1.50,3.75,2.25,41.67,30,'PRECIO_INFERIOR' FROM resultado;
    """)
    assert 'data-external="7.50"' in visitor.request("/")[1]
    _, dashboard = visitor.request(f"/?productId={product_id}&sourceId={source_id}")
    assert 'data-dialog-for="datos-precios"' in dashboard and 'data-dialog-for="filtro-evolucion"' in dashboard
    assert 'data-external="7.50"' in dashboard and "S/ -1.50" in dashboard and "Tienda de prueba" in dashboard

    _, detail = visitor.request(f"/productos?selected={product_id}&category=L%C3%A1cteos&state=monitored")
    assert 'id="tarjetas-productos"' in detail and 'id="detalle-historial"' in detail
    assert 'data-own="9.00"' in detail and "Tienda de prueba" in detail
    assert f'href="/monitoreo?productId={product_id}"' in detail
    assert "Ese producto ya no está disponible" in visitor.request("/monitoreo?productId=999999")[1]
    _, limited_detail = limited.request(f"/productos?selected={product_id}")
    assert 'id="detalle-producto"' in limited_detail and 'id="detalle-historial"' not in limited_detail

    assert "Tienda de prueba" in visitor.request("/reportes?tipo=HISTORIAL")[1]
    today = date.today()
    form = dict(tipo="HISTORIAL", desde=(today - timedelta(days=1)).isoformat(), hasta=today.isoformat())
    assert "Descargar PDF" in visitor.request("/reportes?" + urllib.parse.urlencode(form))[1]
    visitor.request("/reportes/exportar", dict(form, formato="PDF"), expected=403)
    limited.post("/reportes/exportar", "/productos", dict(form, formato="PDF"), 403)
    for kind, suffix, mime in [
        ("PDF", ".pdf", "application/pdf"),
        ("XLSX", ".xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    ]:
        headers, data = analyst.request("/reportes/exportar",
            dict(form, formato=kind, _csrf=analyst.csrf("/reportes")), binary=True)
        assert headers.get_content_type() == mime and "attachment" in headers["Content-Disposition"]
        assert suffix in headers["Content-Disposition"] and "no-store" in headers["Cache-Control"]
        if kind == "PDF":
            assert data.startswith(b"%PDF-") and data.rstrip().endswith(b"%%EOF")
        else:
            with ZipFile(BytesIO(data)) as workbook:
                assert "xl/worksheets/sheet1.xml" in workbook.namelist()
                assert b"Tienda de prueba" in workbook.read("xl/sharedStrings.xml")
    assert sql("SELECT count(*) FROM reporte WHERE tipo='HISTORIAL';") == "2"

    sql("INSERT INTO alerta(comparacion_id,tipo) SELECT id,'PRECIO_INFERIOR' FROM comparacion;")
    assert "PRECIO INFERIOR" in visitor.request("/alertas?estado=PENDIENTE")[1]

    # Prueba opcional con una ficha pública real. Se escribe solo en el esquema de prueba.
    if plaza_url := os.environ.get("WEB_TEST_PLAZA_URL"):
        headers, _ = visitor.post("/productos/plaza-vea", "/productos", {"url": plaza_url})
        assert headers["Location"].endswith("/productos/plaza-vea"), "La ficha pública no produjo una captura válida."
        _, preview = visitor.request("/productos/plaza-vea")
        token = re.search(r'name="token" value="([^"]+)"', preview).group(1)
        reviewed = dict(product, id=0, code="PV-WEB-TEST", price="999.00", token=token,
                        reviewed="true", condition="Precio de ficha de prueba")
        visitor.post("/productos/plaza-vea/confirmar", "/productos/plaza-vea", reviewed)
        assert sql("""
            SELECT count(*) FROM producto p JOIN producto_referencia r ON r.producto_id=p.id
            WHERE p.codigo='PV-WEB-TEST' AND p.precio=r.precio AND p.precio<>999;
        """) == "1"
        visitor.post("/productos/plaza-vea/confirmar", "/productos", reviewed)
        assert sql("SELECT count(*) FROM producto WHERE codigo='PV-WEB-TEST';") == "1"
        print("Importación en vivo verificada: captura, revisión, precio protegido, evidencia y confirmación única.")

    visitor.post("/monitoreo", "/monitoreo", dict(productId=product_id, minutes=50))
    assert sql(f"SELECT activo || ':' || programado FROM producto_fuente WHERE producto_id={product_id} AND fuente_id={source_id};") == "false:false"
    visitor.post("/roles", "/roles", dict(code="REVISION_WEB", name="Revisión web", active="true", modules=["PRODUCTOS"]))
    assert sql("SELECT count(*) FROM rol_permiso WHERE rol='REVISION_WEB' AND modulo='PRODUCTOS';") == "1"
    account = dict(id=0, username="revision_web", name="Cuenta de revisión", password=PASSWORD,
                   role="REVISION_WEB", active="true")
    visitor.post("/usuarios", "/usuarios", account)
    new_user = Browser(base)
    new_user.login("revision_web")
    new_user.request("/productos")
    new_user.request("/usuarios", expected=403)
    account_id = sql("SELECT id FROM usuario WHERE nombre_usuario='revision_web';")
    visitor.post("/usuarios", "/usuarios", dict(account, id=account_id, password="", active="false"))
    assert "/login?expired" in new_user.request("/productos", expected=302)[0]["Location"]
    sql("UPDATE usuario SET activo=FALSE WHERE nombre_usuario='limitado';")
    assert "/login?expired" in limited.request("/productos", expected=302)[0]["Location"]
    visitor.post("/logout", "/", {})
    visitor.request("/", expected=302)


def main():
    if not JAR.is_file():
        raise SystemExit("Compila primero con mvn -Pweb package.")
    sql(f"CREATE SCHEMA {SCHEMA};", "public")
    try:
        sql((ROOT / "database/schema_monitoreo_precios_final.sql").read_text(encoding="utf-8"))
        salt = secrets.token_bytes(16)
        digest = hashlib.pbkdf2_hmac("sha256", PASSWORD.encode(), salt, 210_000)
        password_hash = "210000:" + ":".join(base64.b64encode(value).decode() for value in (salt, digest))
        sql(f"""
            INSERT INTO rol_definicion(codigo,nombre) VALUES ('SOLO_PRODUCTOS','Solo productos');
            INSERT INTO rol_permiso(rol,modulo) VALUES ('SOLO_PRODUCTOS','PRODUCTOS');
            INSERT INTO usuario(nombre_usuario,nombre,rol,password_hash) VALUES
            ('admin','Administrador de prueba','ADMIN','{password_hash}'),
            ('limitado','Acceso limitado','SOLO_PRODUCTOS','{password_hash}'),
            ('analista','Analista de prueba','ANALISTA','{password_hash}');
        """)
        with socket.socket() as sock:
            sock.bind(("127.0.0.1", 0))
            port = sock.getsockname()[1]
        env = dict(os.environ, PORT=str(port), DB_SCHEMA=SCHEMA, WEB_BIND_ADDRESS="127.0.0.1", WEB_SECURE_COOKIE="false")
        # Simula un esquema anterior con el rol original más un rol personalizado.
        sql("""DELETE FROM schema_migration WHERE version=10;
            DELETE FROM rol_permiso WHERE rol='ANALISTA'
            AND modulo IN ('INICIO','FUENTES','MONITOREO','FICHAS','REPORTES');""")
        for _ in range(2):
            subprocess.run(["java", "-jar", str(JAR), "--migrate-role-permissions"],
                           env=env, cwd=ROOT, check=True, capture_output=True)
        assert sql("SELECT count(*) FROM rol_permiso WHERE rol='ANALISTA';") == "8"
        assert sql("SELECT count(*) FROM rol_permiso WHERE rol='SOLO_PRODUCTOS';") == "1"
        with tempfile.TemporaryFile(mode="w+", encoding="utf-8") as log:
            with subprocess.Popen(["java", "-jar", str(JAR)], env=env, cwd=ROOT, stdout=log, stderr=log) as process:
                try:
                    base = f"http://127.0.0.1:{port}"
                    for _ in range(90):
                        try:
                            Browser(base).request("/health/live")
                            break
                        except urllib.error.URLError:
                            if process.poll() is not None:
                                raise
                            time.sleep(0.25)
                    else:
                        raise AssertionError("No arrancó el servidor web de prueba.")
                    verify(base)
                except Exception:
                    log.seek(0)
                    print(log.read())
                    raise
                finally:
                    process.terminate()
    finally:
        sql(f"DROP SCHEMA {SCHEMA} CASCADE;", "public")
    print("Prueba web completa: navegación, catálogo, fuentes, monitoreo, dashboard, permisos y sesión.")


if __name__ == "__main__":
    main()
