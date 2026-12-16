# Tienda local de pruebas

Tienda independiente del aplicativo Java. Solo permite crear, editar y eliminar productos. No requiere instalar paquetes: utiliza Node.js 18 o posterior y guarda el catálogo en data/productos.json. Esa carpeta es privada y se excluye de Git.

## Iniciar

Abre Iniciar.cmd o ejecuta ./tienda-pruebas/Iniciar.ps1 desde PowerShell. El servidor queda en segundo plano y escucha únicamente en 127.0.0.1.

- Catálogo: http://127.0.0.1:8877/
- Administración: http://127.0.0.1:8877/admin
- Detener: Detener.cmd o ./tienda-pruebas/Detener.ps1

Puedes elegir otro puerto con Iniciar.ps1 -Puerto 8878. No es un servicio de producción ni se publica en internet. Si no existe el archivo de datos, se crea un único ejemplo: Agua CIELO Sin Gas Bidón 7L a S/4.90. Después, el catálogo que edites se conserva al reiniciar; un catálogo vacío permanece vacío.

## Probar las alertas

1. En el aplicativo, registra o utiliza el producto de Plaza Vea equivalente al que crearás en esta tienda.
2. En esta tienda crea el mismo nombre, marca, presentación y capacidad. Coloca un precio menor que el precio propio; por ejemplo, S/4.90 si el precio propio es S/5.90.
3. En Fuentes del aplicativo crea Tienda local con URL http://127.0.0.1:8877/ y estrategia AUTO. No uses localhost en un lado y 127.0.0.1 en el otro al configurar sus vínculos.
4. En Configurar monitoreo selecciona el producto, marca Tienda local y guarda.
5. En Extracción y homologación selecciona el producto e inicia la extracción. Aparece la fuente local, el precio capturado y la diferencia.
6. Verifica que sea equivalente, escribe la evidencia y pulsa Confirmar y comparar. Solo entonces se guarda la comparación y la alerta correspondiente.
7. Edita el precio de la tienda a un valor igual o mayor que el propio y repite. No se crea una nueva alerta de precio inferior; la alerta anterior permanece en el histórico.
8. Elimina el producto y repite. La fuente informa SIN RESULTADOS y conserva el historial previo del monitor.

El nombre y presentación deben coincidir. Una alerta de posible pérdida también depende del costo propio. El precio de ejemplo de Plaza Vea es ilustrativo; utiliza el valor que tu aplicativo tenga registrado.

## Cómo se prueba el scraping

La tienda entrega formularios de búsqueda GET, enlaces a fichas y un único Product JSON-LD por ficha con Offer.price, priceCurrency PEN y disponibilidad. El buscador y el precio se leen en el HTML servido por HTTP; no hay una respuesta especial para el aplicativo, ni se insertan resultados en su base. No usa JavaScript para cargar precios.

Las escrituras usan un archivo temporal y reemplazo; los formularios validan precio positivo y protegen el envío con token y comprobación de origen. El contenido se escapa para HTML y JSON. Los logs están en ../.local/tienda-out.log y tienda-error.log.

Pruebas HTTP: node --test tienda-pruebas/server.test.mjs. La integración Java localStoreCrudScrapingAndAlerts utiliza un proceso de tienda en puerto temporal, realiza CRUD HTTP y verifica la homologación y las alertas en un esquema PostgreSQL de pruebas. No modifica el catálogo del usuario.
