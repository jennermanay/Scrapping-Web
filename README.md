## Inicio web en Windows

Abre `Iniciar.cmd`. El lanzador inicia Spring Boot y utiliza la configuración de `MONITOREO_CONFIG`, la configuración local `config/database.properties` o el archivo compartido `../config/database.properties`, según corresponda. Las variables `DB_URL`, `DB_USER` y `DB_PASSWORD`, cuando están definidas, tienen prioridad en el servidor.

En esta PC el archivo compartido corresponde a `C:\Users\jenne\Documents\Scrapping Web\config\database.properties`. La configuración de ejemplo sirve para instalar en otro equipo. Se requiere JDK 21 de 64 bits y Maven.

Para seleccionar otro archivo, ejecuta `./Iniciar-Web.ps1 -ConfigPath "C:\ruta\database.properties"`.
# Monitoreo comercial de precios

Proyecto Java con una interfaz web en Spring Boot y una aplicación de escritorio en JavaFX. Ambas usan PostgreSQL. La web incluye el dashboard, catálogo, importación Plaza Vea, fuentes, monitoreo, homologación, alertas, administración de usuarios y roles, y reportes para descargar o enviar por correo en PDF y Excel.

## Primera instalación

Si recibiste el proyecto para revisarlo, sigue la [guía para instalar y probar en otro equipo](docs/primera-instalacion.md).

## Inicio rápido en macOS

Requisitos: JDK 21 o compatible, Maven y la base PostgreSQL del proyecto. Desde la carpeta que contiene `pom.xml`, indica la ruta de tu archivo **existente** de conexión.

```bash
export MONITOREO_CONFIG="/ruta/a/tu/config/database.properties"
mvn -Pweb spring-boot:run
```

Abre [http://127.0.0.1:8080](http://127.0.0.1:8080) e ingresa con una cuenta del sistema. La instalación local habitual usa PostgreSQL en el puerto **5432**. Cambia la ruta si tu archivo está en otra carpeta. En Windows puedes definirla con `$env:MONITOREO_CONFIG = "C:\ruta\config\database.properties"`.

Para iniciar el escritorio desde el mismo proyecto, ejecuta `mvn javafx:run`. En Windows `Iniciar.cmd` inicia la versión web.

## Documentación vigente

| Guía | Contenido |
|---|---|
| [Uso y operación](docs/uso.md) | Conexión, módulos, exportación y límites |
| [Arquitectura y base de datos](docs/arquitectura-y-datos.md) | Estructura, responsabilidades, esquema y mantenimiento |
| [Edición visual](docs/edicion-visual-web.md) | Selectores independientes y cómo mover o redimensionar cada panel |
| [Pruebas](docs/pruebas.md) | Comprobaciones Java, HTTP y tienda local |

El paquete incluye un ejemplo de configuración. El archivo que contiene tus credenciales va fuera de la entrega.


## Estilos de todas las pantallas web

El archivo único es src/main/resources/static/css/comercial/estilos.css. Busca el nombre de la pantalla o el ID de la tarjeta para modificar sus reglas. La guía de edición visual identifica los bloques de cada pantalla.
