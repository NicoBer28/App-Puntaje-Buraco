/**
 * Recibe las fotos de fichas que manda la app y las guarda en una carpeta de Drive con la forma de
 * un dataset de YOLO: images/ (las fotos), labels/ (las cajas corregidas) y meta/ (lo que vio el
 * detector, el teléfono, etc.). El paso a paso está en README.md, al lado de este archivo.
 *
 * Se configura en Configuración del proyecto → Propiedades del script (no acá, para que la clave
 * no quede en el repositorio):
 *   CLAVE       la misma que claveEnvioFotos en local.properties
 *   CARPETA_ID  el id de la carpeta de Drive (lo que sigue a /folders/ en su dirección)
 *
 * El script solo hace lo que está escrito acá: guardar archivos en esa carpeta. Quien tenga la
 * dirección no puede leer, borrar ni ver nada de la cuenta.
 */

// Topes por si la dirección y la clave se filtran (se pueden sacar del APK): con estos números,
// alguien que quiera llenar el Drive sube como mucho ~1 GB por día, y el script deja de aceptar
// fotos antes de que el Drive se llene.
const MAXIMO_POR_HORA = 60;
const MAXIMO_POR_DIA = 200;
const MAXIMO_BYTES_IMAGEN = 5 * 1024 * 1024;
const MAXIMO_CARACTERES_PEDIDO = 8 * 1024 * 1024;
const MAXIMO_FICHAS = 300;
const MAXIMO_CARACTERES_META = 200000;
const OCUPACION_MAXIMA_DRIVE = 0.9;
const ESPERA_MAXIMA_MS = 20000;

const FORMATO_ID = /^\d{13}-[0-9a-f]{8}$/;
const NUMERO_0_A_1 = /^(0(\.\d+)?|1(\.0+)?)$/;

function doPost(e) {
  let respuesta;
  try {
    respuesta = recibir(e);
  } catch (error) {
    console.error(error);
    respuesta = { ok: false, error: 'interno' };
  }
  return ContentService.createTextOutput(JSON.stringify(respuesta)).setMimeType(ContentService.MimeType.JSON);
}

function recibir(e) {
  const propiedades = PropertiesService.getScriptProperties();
  const clave = propiedades.getProperty('CLAVE');
  const carpetaId = propiedades.getProperty('CARPETA_ID');
  if (!clave || !carpetaId) return { ok: false, error: 'configuracion' };

  const contenido = e && e.postData && e.postData.contents;
  if (typeof contenido !== 'string' || contenido.length > MAXIMO_CARACTERES_PEDIDO) {
    return { ok: false, error: 'invalido' };
  }
  let pedido;
  try {
    pedido = JSON.parse(contenido);
  } catch (_) {
    return { ok: false, error: 'invalido' };
  }
  if (!pedido || typeof pedido.clave !== 'string' || !mismaClave(pedido.clave, clave)) {
    return { ok: false, error: 'clave' };
  }

  const foto = validar(pedido);
  if (!foto) return { ok: false, error: 'invalido' };

  // De a un pedido por vez: los contadores y las subcarpetas no se pisan.
  const candado = LockService.getScriptLock();
  if (!candado.tryLock(ESPERA_MAXIMA_MS)) return { ok: false, error: 'limite' };
  try {
    const carpeta = DriveApp.getFolderById(carpetaId);
    const nombre = nombreDe(foto);
    // La app reintenta si no le llegó la respuesta: si la foto ya está, no se guarda dos veces.
    if (subcarpeta(carpeta, 'images').getFilesByName(nombre + '.jpg').hasNext()) return { ok: true };
    if (DriveApp.getStorageUsed() > DriveApp.getStorageLimit() * OCUPACION_MAXIMA_DRIVE) {
      return { ok: false, error: 'lleno' };
    }
    if (!contar(propiedades)) return { ok: false, error: 'limite' };
    guardar(carpeta, nombre, foto);
    return { ok: true };
  } finally {
    candado.releaseLock();
  }
}

/** El pedido con sus datos ya revisados, o null si algo no tiene la forma esperada. */
function validar(pedido) {
  if (typeof pedido.id !== 'string' || !FORMATO_ID.test(pedido.id)) return null;
  if (typeof pedido.etiquetas !== 'string' || !etiquetasValidas(pedido.etiquetas)) return null;
  if (typeof pedido.imagen !== 'string' || typeof pedido.meta !== 'object' || pedido.meta === null) return null;

  let bytes;
  try {
    bytes = Utilities.base64Decode(pedido.imagen);
  } catch (_) {
    return null;
  }
  // Un JPEG empieza con FF D8 FF (en Apps Script los bytes van de -128 a 127).
  if (bytes.length < 3 || bytes.length > MAXIMO_BYTES_IMAGEN) return null;
  if (bytes[0] !== -1 || bytes[1] !== -40 || bytes[2] !== -1) return null;

  const meta = JSON.stringify(pedido.meta, null, 2);
  if (meta.length > MAXIMO_CARACTERES_META) return null;

  return { id: pedido.id, bytes: bytes, etiquetas: pedido.etiquetas, meta: meta, corregida: pedido.meta.corregida === true };
}

/** Formato YOLO: una línea por ficha, `clase cx cy ancho alto`, con todo menos la clase entre 0 y 1. */
function etiquetasValidas(etiquetas) {
  if (etiquetas === '') return true;
  const lineas = etiquetas.split('\n');
  if (lineas.length > MAXIMO_FICHAS) return false;
  return lineas.every(function (linea) {
    const partes = linea.split(' ');
    return partes.length === 5 && /^\d{1,2}$/.test(partes[0]) &&
      partes.slice(1).every(function (numero) { return NUMERO_0_A_1.test(numero); });
  });
}

/** Fecha y hora de la foto (el id empieza con ella), y si se corrigió a mano. */
function nombreDe(foto) {
  const fecha = new Date(Number(foto.id.slice(0, 13)));
  const prefijo = Utilities.formatDate(fecha, Session.getScriptTimeZone(), 'yyyyMMdd-HHmmss');
  return prefijo + '-' + foto.id.slice(14) + (foto.corregida ? '-corregida' : '');
}

function guardar(carpeta, nombre, foto) {
  subcarpeta(carpeta, 'images').createFile(Utilities.newBlob(foto.bytes, 'image/jpeg', nombre + '.jpg'));
  subcarpeta(carpeta, 'labels').createFile(nombre + '.txt', foto.etiquetas, 'text/plain');
  subcarpeta(carpeta, 'meta').createFile(nombre + '.json', foto.meta, 'application/json');
}

function subcarpeta(carpeta, nombre) {
  const existentes = carpeta.getFoldersByName(nombre);
  return existentes.hasNext() ? existentes.next() : carpeta.createFolder(nombre);
}

/** Cuenta la foto si no se pasó de los topes de la hora y del día (en UTC). Borra los contadores viejos. */
function contar(propiedades) {
  const ahora = new Date();
  const hora = 'h' + Utilities.formatDate(ahora, 'UTC', 'yyyyMMddHH');
  const dia = 'd' + Utilities.formatDate(ahora, 'UTC', 'yyyyMMdd');
  const todas = propiedades.getProperties();
  const enLaHora = Number(todas[hora] || 0);
  const enElDia = Number(todas[dia] || 0);
  if (enLaHora >= MAXIMO_POR_HORA || enElDia >= MAXIMO_POR_DIA) return false;

  Object.keys(todas)
    .filter(function (nombre) { return /^[hd]\d+$/.test(nombre) && nombre !== hora && nombre !== dia; })
    .forEach(function (nombre) { propiedades.deleteProperty(nombre); });
  const nuevos = {};
  nuevos[hora] = String(enLaHora + 1);
  nuevos[dia] = String(enElDia + 1);
  propiedades.setProperties(nuevos);
  return true;
}

/** Compara sin cortar en el primer carácter distinto, para no dar pistas por el tiempo de respuesta. */
function mismaClave(recibida, esperada) {
  if (recibida.length !== esperada.length) return false;
  let diferencia = 0;
  for (let i = 0; i < esperada.length; i++) diferencia |= recibida.charCodeAt(i) ^ esperada.charCodeAt(i);
  return diferencia === 0;
}

/**
 * Para correr a mano desde el editor la primera vez: pide los permisos y revisa la configuración.
 * No envía ni guarda ninguna foto.
 */
function probar() {
  const propiedades = PropertiesService.getScriptProperties();
  const clave = propiedades.getProperty('CLAVE');
  const carpetaId = propiedades.getProperty('CARPETA_ID');
  if (!clave || clave.length < 20) throw new Error('Falta la propiedad CLAVE (o tiene menos de 20 caracteres)');
  if (!carpetaId) throw new Error('Falta la propiedad CARPETA_ID');
  const carpeta = DriveApp.getFolderById(carpetaId);
  ['images', 'labels', 'meta'].forEach(function (nombre) { subcarpeta(carpeta, nombre); });
  const usado = DriveApp.getStorageUsed() / DriveApp.getStorageLimit();
  console.log('Todo listo. Carpeta: «' + carpeta.getName() + '». Drive ocupado: ' + Math.round(usado * 100) + ' %');
}
