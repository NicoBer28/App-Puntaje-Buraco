# Envío de fotos para reentrenar el detector

Cuando alguien suma fichas desde una foto, la app guarda esa foto con las fichas **ya corregidas
a mano** y la manda, solo con Wi-Fi, a un script de Google (`Codigo.gs`). El script la guarda en
una carpeta de Drive con la forma de un dataset de YOLO:

```
<carpeta>/
├── images/   20261224-153012-1a2b3c4d.jpg              la foto (3072 px de lado mayor)
├── labels/   20261224-153012-1a2b3c4d.txt              las cajas finales, formato YOLO
└── meta/     20261224-153012-1a2b3c4d.json             lo que vio el detector, el teléfono…
```

Las fotos en las que se corrigió algo terminan en `-corregida`. Son las que más le enseñan al
modelo: justo los casos en los que falló (reflejos, poca luz).

Las etiquetas salen de lo que confirmó quien sacó la foto, así que **hay que revisarlas antes de
entrenar**: alguien puede haber sumado sin mirar. Revisar es mucho más rápido que dibujar las cajas.

## Configurarlo (una sola vez)

1. **Usar una cuenta de Google aparte** (recomendado), por ejemplo una cuenta nueva solo para la app.
   Ver [Seguridad](#seguridad) para el porqué. Desde esa cuenta se puede compartir la carpeta con
   tu cuenta de siempre.
2. En Drive, crear una carpeta (por ejemplo «Fotos fichas»). Su id es lo que sigue a `/folders/`
   en la dirección.
3. Generar una clave larga al azar:
   ```bash
   openssl rand -hex 24
   ```
4. Entrar a [script.google.com](https://script.google.com) → **Nuevo proyecto**. Borrar lo que
   trae y pegar el contenido de `Codigo.gs`.
5. **Configuración del proyecto** (el engranaje) → **Propiedades del script** → agregar:
   - `CLAVE`: la clave del paso 3.
   - `CARPETA_ID`: el id del paso 2.
6. En el editor, elegir la función `probar` y tocar **Ejecutar**. Google pide permisos. Como el
   script es tuyo y no está verificado por Google, aparece «Google no verificó esta app»: tocar
   **Configuración avanzada → Ir a … (no seguro)**. En el registro tiene que decir «Todo listo».
7. **Implementar → Nueva implementación** → tipo **Aplicación web**:
   - Ejecutar como: **Yo**.
   - Quién tiene acceso: **Cualquier usuario**. Hace falta porque la app no inicia sesión en
     Google. La clave es la que filtra quién puede subir.

   Copiar la **URL de la aplicación web** (termina en `/exec`).
8. En `local.properties` (no se versiona), agregar:
   ```properties
   urlEnvioFotos=https://script.google.com/macros/s/…/exec
   claveEnvioFotos=<la clave del paso 3>
   ```
9. Compilar el APK de nuevo y pasárselo a la familia. Sin esas dos líneas la app no envía nada y la
   opción no aparece en Configuración.

Para probar: sacar una foto, corregir una ficha, sumar, y esperar a tener Wi-Fi. WorkManager puede
tardar unos minutos. Si no llega, en Logcat filtrar por `EnvioFotos`; en el script,
**Ejecuciones** muestra cada pedido y sus errores.

### Cambiar el script después

**Implementar → Gestionar implementaciones** → lápiz → Versión: **Nueva versión**. Así se mantiene
la misma URL. Si se crea una implementación nueva, cambia la URL y hay que recompilar el APK.

## Cómo funciona en la app

- Se envía al tocar **Sumar** o **Restar** con una foto analizada, no al sacarla: así van las
  correcciones. Lo que se suma desde la vista en vivo no se envía (es de baja resolución y no se
  pudo corregir).
- Se guarda primero en el teléfono (`files/envio_fotos/`): si no hay Wi-Fi, o se cierra la app,
  se manda después. Como mucho quedan 50 esperando; con más, se descartan las más viejas.
- Solo con Wi-Fi y batería no baja. Si falla, WorkManager reintenta cada vez más espaciado.
- Como mucho 30 fotos por hora desde un mismo teléfono, por si un error de la app intentara
  mandar fotos sin parar.
- Se puede apagar en **Configuración → Detección de fichas**. Viene prendido.
- No se manda nada de la cuenta ni de los jugadores: la foto, las cajas, la marca y el modelo del
  teléfono, la versión de Android y la de la app.

El código está en `data/.../data/entrenamiento/`.

## Seguridad

**¿Pueden entrar a mi cuenta?** No. La URL no da acceso a la cuenta: Google solo ejecuta
`doPost` de `Codigo.gs`, que lo único que hace es crear archivos en la carpeta configurada. Nadie
puede cambiar el código del script sin entrar a tu cuenta, y el script no lee, lista ni borra nada.

**¿Por qué entonces una cuenta aparte?** Por dos cosas:

- Para crear archivos en una carpeta, Google le pide al script permiso sobre **todo el Drive**.
  No existe un permiso de «solo esta carpeta» para este tipo de script. El código no usa ese
  permiso para nada más, pero si algún día te equivocás al editarlo, mejor que sea en una cuenta
  donde no hay nada importante.
- El espacio de Drive se comparte con Gmail y Fotos. Si alguien llena el Drive, mejor que no sea
  el tuyo.

**¿Qué pasa si alguien saca la URL y la clave del APK?** Se puede: cualquier valor que va dentro
de un APK se puede extraer. Lo peor que puede hacer es subir fotos basura. Para eso están los
topes del script, que no dependen del teléfono:

| Tope | Valor | En `Codigo.gs` |
|---|---|---|
| Fotos por hora (entre todos) | 60 | `MAXIMO_POR_HORA` |
| Fotos por día (entre todos) | 200 | `MAXIMO_POR_DIA` |
| Tamaño de cada foto | 5 MB | `MAXIMO_BYTES_IMAGEN` |
| Drive ocupado | deja de aceptar al 90 % | `OCUPACION_MAXIMA_DRIVE` |

Además, solo acepta JPEG de verdad (revisa los primeros bytes), etiquetas con el formato de YOLO e
ids con el formato de la app, y no guarda dos veces la misma foto.

Si pasa: cambiar `CLAVE` en las propiedades del script corta todo al instante (los APK viejos
dejan de poder subir), y después recompilar con la clave nueva. Para apagarlo del todo:
**Gestionar implementaciones → Archivar**.

Si en algún momento la app se publica, esto ya no alcanza: habría que pasar a algo con
autenticación (por ejemplo Firebase Storage con App Check) y pedir el consentimiento de forma
explícita.

## Usar las fotos para entrenar

1. Descargar la carpeta de Drive (Drive la baja como ZIP).
2. Subir `images/` y `labels/` a Roboflow o CVAT y revisar las cajas. Conviene empezar por las
   `-corregida`.
3. Seguir desde el paso 3 de [`scripts/deteccion/README.md`](../deteccion/README.md) (recortar a la
   escala de la app, entrenar, medir).

Separar algunas fotos para validación **antes** de entrenar. Son las primeras fotos reales que el
modelo no vio, y sirven para medir de verdad.
