# SRS — Launcher personal anti-scroll

**Versión:** 2.0 (primero el control, razones sin permiso temporal, sin regla "Al despertar" ni bloqueo de Ajustes, publicación desde `main`)
**Fecha:** 14/12/2026
**Plataforma:** Android 13 (API 33), Motorola
**Uso:** personal, instalación directa (sideload), sin publicación en Play Store

Los requisitos eliminados conservan su número y quedan marcados. Los términos están definidos en [CONTEXT.md](../CONTEXT.md) y las decisiones técnicas en [docs/adr/](adr/).

---

## 1. Introducción

### 1.1 Propósito
Este documento define los requisitos de un launcher Android personalizado. Su objetivo es reducir el uso impulsivo del celular, en especial el scroll en redes sociales al despertar y antes de dormir. La idea es correr ese uso a horarios elegidos conscientemente.

### 1.2 Alcance
La app tiene dos componentes en un mismo APK:

1. **Launcher (interfaz):** reemplaza la pantalla de inicio de Android. Muestra estadísticas de uso, las apps elegidas, el resto de las apps y una bandeja de notificaciones filtradas.
2. **Servicio de control (cumplimiento):** aplica bloqueos y pedidos de razón sin importar desde dónde se abra la app (launcher, recientes, notificaciones, links, otras apps).

> **Principio de diseño:** el launcher es solo una puerta de entrada. El bloqueo real lo hace el servicio de control, porque Android permite abrir apps por muchas otras vías.

### 1.3 Definiciones

Los términos del proyecto (objetivo, regla, franja, razón, ingreso, cambio que afloja, etc.) están definidos en [CONTEXT.md](../CONTEXT.md). En este documento, **DND** es el modo No molestar de Android.

---

## 2. Descripción general

### 2.1 Problema
- Apertura de apps sin motivo, por hábito.
- Scroll prolongado al despertar y antes de dormir.
- Acceso a YouTube a través de Chrome.

### 2.2 Usuario
Único usuario: el dueño del dispositivo. La app no ofrece ninguna forma de saltear un bloqueo desde el celular. Si la app falla, existe un rescate desde la PC (RF-84). Las urgencias reales (llamadas, contactos prioritarios, WhatsApp Business) ya están cubiertas por la configuración de No molestar de Android y no dependen de esta app.

### 2.3 Restricciones
- Android 13 como versión mínima y objetivo de pruebas.
- Instalación por sideload: el servicio de accesibilidad requiere habilitar la "configuración restringida" desde la info de la app.
- Desarrollo sin Android Studio: VS Code, SDK por línea de comandos, Gradle y pruebas en el dispositivo físico vía `adb`.
- Entorno de desarrollo: Ubuntu + Hyprland, 16 GB de RAM.

### 2.4 Supuestos
- El usuario acepta que la app no puede impedir su propia desinstalación. El objetivo es que desactivarla cueste más que el impulso.
- La app no protege los Ajustes de Android ni detecta cambios en la hora del celular: llegar hasta ahí ya es suficiente fricción ([ADR 0001](adr/0001-no-proteger-ajustes-de-android.md)).
- El usuario silencia manualmente, desde los ajustes de Android, las notificaciones de las apps de nivel "Filtrada" o "Ignorada", para evitar sonido o aparición momentánea antes de que la app las intercepte.

---

## 3. Requisitos funcionales

### 3.1 Estructura de navegación

| ID | Requisito |
|---|---|
| RF-01 | La app se registra como launcher (pantalla de inicio) de Android. |
| RF-02 | El launcher tiene tres pantallas navegables por deslizamiento horizontal: **Notificaciones filtradas → Principal → Todas las apps**, y abre en Principal: el dedo hacia la derecha muestra las filtradas y hacia la izquierda, las apps. El botón de inicio vuelve a Principal. |
| RF-03 | El botón de inicio de Android siempre vuelve a la pantalla Principal. |
| RF-04 | Existe una pantalla de **Configuración**, accesible desde la pantalla Principal mediante un gesto deliberado (ej. pulsación larga sobre la hora). Mientras no exista el launcher (fase 1), se abre desde el ícono de la app. |
| RF-90 | La Configuración muestra arriba los avisos y los cambios pendientes o que se pueden deshacer, y debajo una fila por tema con su estado. Reglas, bloqueo manual, pedido de razón, favoritas, fondo, niveles de notificación, historial y diagnóstico tienen cada uno su pantalla. Reglas, bloqueo manual, pedido de razón y niveles muestran arriba sus propios cambios en espera y los que se pueden deshacer. Elegir apps y sitios, niveles de notificación y la elección inicial tienen un campo para buscar por nombre, sin distinguir mayúsculas ni acentos; al elegir objetivos, el mismo campo agrega un sitio si lo escrito es un dominio. Favoritas tiene un "+" que abre el selector de apps. El launcher sigue sin buscador (RF-14). |

### 3.2 Fondo de pantalla

| ID | Requisito |
|---|---|
| RF-05 | El usuario puede elegir entre usar el fondo del sistema o una imagen propia, seleccionada con el selector de fotos de Android. |
| RF-06 | El texto sobre el fondo debe mantenerse legible (ej. velo oscuro configurable). |
| RF-89 | Las horas que se muestran siguen el formato de Android (12 o 24 h) en toda la app; el log y el reporte usan 24 h. Los íconos que reemplazan palabras tienen descripción para accesibilidad. |

### 3.3 Pantalla Principal

| ID | Requisito |
|---|---|
| RF-07 | Muestra arriba la **hora actual**, grande. |
| RF-08 | Muestra la **cantidad de desbloqueos del día**, como ícono y número. |
| RF-09 | Muestra el **tiempo de uso del día** (horas y minutos), como ícono y número. |
| RF-10 | Abajo, muestra en grande y **solo con su nombre** las apps marcadas como favoritas por el usuario, en el orden que él defina. |
| RF-11 | Las estadísticas se calculan desde la medianoche local. |

### 3.4 Pantalla Todas las apps

| ID | Requisito |
|---|---|
| RF-12 | Lista todas las apps instaladas que no son favoritas. |
| RF-13 | Orden alfabético fijo. **No** se ordena por uso reciente ni frecuencia. |
| RF-14 | **No** hay búsqueda ni filtro. |
| RF-15 | Cada app se muestra con su ícono en blanco y negro y su nombre. |
| RF-16 | _Eliminado en la versión 2.0._ Era un retraso antes de abrir una app; las razones ya cumplen esa función. |
| RF-76 | Las apps con un bloqueo activo se muestran en su lugar de siempre en gris y con un candado, tanto en esta pantalla como en la Principal. |
| RF-77 | La pulsación larga sobre una app, en esta pantalla o en la Principal, abre un menú con "Agregar a favoritas" (o "Quitar") e "Información de la app", que abre la pantalla de Android desde donde se desinstala. El orden de las favoritas se cambia en Configuración. |

### 3.5 Notificaciones

#### 3.5.1 Niveles por app

| Nivel | Panel de Android | Pantalla de filtradas | Uso previsto |
|---|---|---|---|
| **Normal** | Sí | No | WhatsApp, llamadas, apps útiles |
| **Filtrada** (por defecto) | No | Sí, en silencio | Instagram, Facebook, X |
| **Ignorada** | No | No | Pinterest, promociones |

| ID | Requisito |
|---|---|
| RF-17 | El usuario asigna un nivel a cada app desde Configuración. El nivel es fijo: no cambia según los bloqueos. Por defecto las apps son "Filtradas": solo notifican las que el usuario pasa a "Normal". El valor por defecto empieza a regir cuando el usuario confirma la **elección inicial** (en el asistente, después de dar el acceso, o en la sección Notificaciones), en la que marca qué apps notifican; vienen marcadas las de teléfono, mensajes, Ajustes de Android y reloj. Se confirma una sola vez, se aplica al instante y conserva los niveles ya elegidos; hasta entonces las apps sin nivel elegido son "Normales". Alcanza a las apps con ícono de inicio, incluidas las que se instalen después; los componentes del sistema sin ícono y syt quedan en "Normal". |
| RF-18 | Las notificaciones de apps "Filtradas" se eliminan del panel de Android y se guardan en la base local. |
| RF-19 | Las notificaciones de apps "Ignoradas" se eliminan del panel de Android y **no** se guardan. |
| RF-20 | Las notificaciones persistentes que el sistema no permite cancelar se dejan intactas. |

#### 3.5.2 Pantalla Notificaciones filtradas

| ID | Requisito |
|---|---|
| RF-21 | Muestra las notificaciones filtradas guardadas, de la más reciente a la más antigua, con ícono de la app, app, hora, título y texto. |
| RF-22 | Permite descartar una notificación o todas. |
| RF-23 | Tocar una notificación abre su contenido exacto si el enlace sigue disponible; si no (ej. después de reiniciar el celular), abre la app de origen. En ambos casos **se aplican los bloqueos y el pedido de razón**. |
| RF-24 | Las notificaciones guardadas se eliminan solas después de un plazo configurable (por defecto, 7 días). |

### 3.6 Motor de reglas de bloqueo

#### 3.6.1 Tipos de regla

| Tipo | Descripción | Ejemplo |
|---|---|---|
| **Permitir solo en** | Bloqueado siempre, salvo en las franjas definidas | Instagram solo 13–14 y 19–20 |
| **Bloquear en** | Libre siempre, salvo en las franjas definidas | X bloqueada 23–09 |
| **No molestar** | Bloquea mientras DND esté activo | Redes bloqueadas al activar DND para trabajar |

El **bloqueo manual** no es una regla: bloquea una sola vez, desde ahora hasta una hora elegida (RF-78).

| ID | Requisito |
|---|---|
| RF-25 | Cada regla define: nombre, tipo, objetivos (apps y/o dominios), franjas si el tipo las usa, y estado (activa/inactiva). |
| RF-26 | Pueden coexistir varias reglas, y un objetivo puede estar en varias. Si está en varias reglas "Permitir solo en", sus franjas se suman: alcanza con que una lo permita. Los demás bloqueos siempre ganan. |
| RF-27 | Las franjas pueden cruzar la medianoche (ej. 23:00–09:00). |
| RF-28 | Las franjas pueden variar por día de la semana (por defecto, todos los días). En una regla "Permitir solo en", los días sin franja quedan bloqueados enteros. |
| RF-78 | **Bloqueo manual:** el usuario elige objetivos y una hora de fin, a un máximo de 24 h. Puede extenderlo, pero no cancelarlo una vez pasado el margen para deshacer (RF-82). Desaparece al terminar. |
| RF-79 | Las **apps esenciales** (Teléfono, Mensajes, Ajustes y el launcher) nunca pueden ser objetivo de un bloqueo ni de un pedido de razón. |

#### 3.6.2 Regla "Al despertar"

_Eliminada en la versión 2.0 (RF-29, RF-30 y RF-31)._ Una regla "Permitir solo en" cubre el momento de despertarse.

#### 3.6.3 Regla de No molestar

| ID | Requisito |
|---|---|
| RF-32 | Mientras DND esté activo (manual o por horario de Android), los objetivos de las reglas "No molestar" quedan bloqueados. Al desactivarse, ese bloqueo termina en el acto y siguen valiendo los demás. |
| RF-33 | DND tiene prioridad sobre las franjas permitidas de cualquier regla "Permitir solo en". |

#### 3.6.4 Evaluación

Solo cuentan las reglas activas. Un objetivo está **bloqueado** si se cumple cualquiera de estas condiciones:

```
bloqueado = regla "No molestar" con DND activo
         O regla "Bloquear en" dentro de franja
         O tiene reglas "Permitir solo en" y ninguna está dentro de franja
         O bloqueo manual en curso
```

| ID | Requisito |
|---|---|
| RF-34 | La evaluación se hace cada vez que un objetivo pasa a primer plano y cada vez que cambia una condición (inicio o fin de franja, DND, bloqueo manual) mientras siga en primer plano. Si un bloqueo empieza durante el uso, aparece la pantalla de bloqueo. |

### 3.7 Pantalla de bloqueo

| ID | Requisito |
|---|---|
| RF-35 | Al intentar usar un objetivo bloqueado, se muestra una pantalla propia con el nombre del objetivo, la causa (qué regla o bloqueo manual) y cuándo se libera. Si la causa es DND, indica que se libera al desactivarlo. |
| RF-36 | La pantalla de bloqueo no tiene ningún botón para saltear el bloqueo. Para apps, solo permite volver al inicio. |
| RF-37 | Si hay varios bloqueos a la vez, se muestra la liberación más lejana. Las reglas "Permitir solo en" cuentan juntas: se liberan en la próxima franja permitida de cualquiera de ellas. |
| RF-80 | Para dominios, la pantalla de bloqueo y la de razón ofrecen además **"Abrir pestaña nueva"**, para poder seguir usando Chrome aunque la pestaña anterior haya quedado en ese sitio. |

### 3.8 Bloqueo de sitios web

| ID | Requisito |
|---|---|
| RF-38 | Las reglas pueden incluir dominios (ej. `youtube.com`). |
| RF-39 | El servicio lee la barra de direcciones de Chrome. Si coincide con un dominio bloqueado, incluyendo subdominios como `m.youtube.com`, muestra la pantalla de bloqueo. Funciona también en incógnito. |
| RF-40 | Otros navegadores instalados deben bloquearse como apps, porque se consideran una puerta trasera. Esto se documenta en la Configuración. |

### 3.9 Razón antes de entrar

| ID | Requisito |
|---|---|
| RF-41 | El usuario marca qué objetivos (apps o dominios) exigen una razón. Es una marca fija, sin horarios. Una app y su sitio se marcan por separado. |
| RF-42 | En cada ingreso a uno de esos objetivos, si está permitido, se muestra una pantalla que exige escribir una razón de **mínimo 50 caracteres** (configurable). No hay forma de saltearla. |
| RF-81 | Hay un **ingreso** nuevo cuando el usuario vuelve a un objetivo después de más de 5 minutos fuera de él. El tiempo con la pantalla apagada cuenta como estar fuera. Una vez adentro no hay límite de tiempo, salvo que empiece un bloqueo. |
| RF-43 | Validación básica: se rechazan textos con caracteres repetidos en exceso (ej. `aaaa…`), sin espacios, o idénticos a una razón ya usada en el día. |
| RF-44 | _Eliminado en la versión 2.0._ Era la elección de duración del permiso temporal. |
| RF-45 | _Eliminado en la versión 2.0._ Era el cierre automático al terminar el permiso temporal. |
| RF-46 | Cada razón se guarda con fecha, hora y objetivo. Se conserva sin límite de tiempo. |
| RF-47 | Si el objetivo está bloqueado, se muestra la pantalla de bloqueo; **no** se ofrece la opción de dar una razón. Una razón nunca levanta un bloqueo. |

### 3.10 Historial y revisión

| ID | Requisito |
|---|---|
| RF-48 | Pantalla (dentro de Configuración) con el historial de razones, filtrable por objetivo y por semana. |
| RF-49 | Muestra la cantidad de intentos de usar objetivos bloqueados por día. Los intentos se registran desde la fase 1 y se conservan sin límite de tiempo. También muestra los intentos de la semana de cada objetivo, y tocar uno filtra por él. |

### 3.11 Protección contra autoboicot

| ID | Requisito |
|---|---|
| RF-50 | **Cambios que aflojan con retraso:** todo cambio que reduce alguna restricción queda pendiente durante 24 h antes de aplicarse. Ejemplos: borrar o desactivar una regla, sacar objetivos, achicar franjas de bloqueo, ampliar franjas permitidas, crear otra regla "Permitir solo en" que sume horario a un objetivo, quitar el pedido de razón, bajar el mínimo de caracteres o pasar una app a un nivel de notificación más visible. |
| RF-51 | Los cambios que endurecen restricciones se aplican al instante. Los cambios estéticos también: no se consideran restricciones. |
| RF-52 | Los cambios pendientes se ven en una lista con cuenta regresiva y pueden cancelarse en cualquier momento. Los controles siguen activos: elegir el valor vigente cancela la espera y elegir otro la reemplaza. |
| RF-53 | _Eliminado en la versión 2.0._ Era el bloqueo de las pantallas de Ajustes de Android. Ver [ADR 0001](adr/0001-no-proteger-ajustes-de-android.md). |
| RF-82 | **Margen para deshacer:** durante los 10 minutos posteriores a un cambio que endurece, incluido un bloqueo manual, se puede volver al estado anterior sin esperar 24 h: con "Deshacer" o eligiendo de nuevo, en su pantalla, algo que no quede más flojo que antes del cambio. Endurecer otra vez no cierra los márgenes abiertos ni los alarga, y se ofrece deshacer hasta el estado más viejo. Terminados los márgenes, o aplicado un cambio que afloja sobre lo mismo, aflojar vuelve a esperar 24 h. |
| RF-83 | **Cambios mixtos:** si una edición afloja algo y endurece otra cosa (ej. mover una franja permitida de 13–14 a 14–15), se aplica completa a las 24 h. Mientras tanto rige la versión anterior. |
| RF-84 | **Rescate desde la PC:** el script `rescue.sh` desactiva por `adb` solo el servicio de accesibilidad de esta app, sin tocar los de otras, y restaura el launcher de Motorola. No depende de que la app funcione y no borra datos. Se documenta en [desarrollo.md](desarrollo.md). |

### 3.12 Escala de grises

_Eliminada (RF-54, RF-55 y RF-56)._ Si hace falta, se activa desde Android.

### 3.13 Registro de errores y diagnóstico

Objetivo: que el usuario, sin conocimientos de Android, pueda reportar cualquier falla con toda la información necesaria para corregirla, copiando y pegando un solo texto.

#### 3.13.1 Registro (log)

| ID | Requisito |
|---|---|
| RF-57 | La app mantiene un log propio en archivos locales, con niveles `ERROR`, `WARN`, `INFO` y `DEBUG`. |
| RF-58 | Cada entrada incluye: fecha y hora con milisegundos, nivel, componente (`Launcher`, `Reglas`, `Accesibilidad`, `Notificaciones`, `Alarmas`, `BD`, etc.), mensaje y, si hay excepción, el stack trace completo. |
| RF-59 | **Cierres inesperados (crashes):** un manejador global captura toda excepción no controlada, en cualquier componente (interfaz o servicios), y la guarda completa en el log antes de que la app se cierre. |
| RF-60 | Al volver a abrir la app después de un crash, la pantalla Principal (o Configuración, mientras no exista el launcher) muestra un aviso: "La app se cerró inesperadamente — ver reporte". |
| RF-61 | Se registran los eventos clave del funcionamiento: evaluación de reglas (qué app, qué reglas aplicaron, resultado), bloqueos mostrados, cambios de DND, notificaciones interceptadas (solo app y nivel), alarmas programadas y disparadas, otorgamiento o revocación de permisos, arranque y detención de servicios. |
| RF-62 | **Modo detallado:** un interruptor en Configuración activa el nivel `DEBUG`. Por defecto se registra desde `INFO`. |
| RF-63 | **Rotación:** máximo 5 archivos de 1 MB cada uno. Al llenarse, se descarta el más antiguo. Los crashes se guardan aparte y se conservan los últimos 10. |
| RF-64 | **Privacidad en el log:** no se registran el contenido de las notificaciones (título ni texto) ni el texto de las razones. Solo app, nivel, longitud y resultado. De los sitios visitados en Chrome solo se registran los dominios que coinciden con un objetivo; el resto no se guarda en ningún lado, ni siquiera en modo detallado. |

#### 3.13.2 Pantalla de diagnóstico

| ID | Requisito |
|---|---|
| RF-65 | Pantalla "Diagnóstico" dentro de Configuración. |
| RF-66 | Muestra el estado de cada permiso y servicio (otorgado o no, activo o detenido), con un botón para ir al ajuste correspondiente. |
| RF-67 | Muestra las reglas activas en este momento y qué apps están bloqueadas ahora, con el motivo. |
| RF-68 | Muestra las últimas 200 entradas del log, filtrables por nivel y componente. |

#### 3.13.3 Exportar reporte

| ID | Requisito |
|---|---|
| RF-69 | Botón **"Generar reporte"** que arma un único texto con: versión de la app y fecha de compilación, modelo del dispositivo, versión de Android, estado de permisos y servicios, configuración resumida (reglas, sin datos personales), último crash (si existe) y las últimas N líneas del log. |
| RF-70 | El reporte se puede **copiar al portapapeles** (para pegarlo en el chat) o **compartir como archivo** `.txt` mediante el menú de compartir de Android. Esto no requiere permiso de Internet. Un ícono en Diagnóstico lo arma, si hace falta, y lo comparte. |
| RF-71 | Opción para incluir en el reporte el log completo en vez de las últimas líneas. |
| RF-72 | Botón para borrar el log. |

#### 3.13.4 Errores durante el desarrollo

| ID | Requisito |
|---|---|
| RF-73 | El proyecto incluye un script `logs.sh` que, con el celular conectado, muestra en la terminal solo los mensajes de esta app desde `adb logcat`, y opcionalmente los guarda en un archivo. |
| RF-74 | El proyecto incluye un script `build.sh` que compila e instala la versión de prueba en el celular y, si falla, guarda la salida completa en `build-error.txt`, listo para pegar en el chat. |
| RF-75 | Todos los mensajes del log propio se envían también a `logcat` con un tag común, para que RF-73 los muestre en tiempo real. |

### 3.14 Versiones e instalación

Ver [ADR 0005](adr/0005-main-publica-la-version-diaria.md).

| ID | Requisito |
|---|---|
| RF-85 | Existen dos versiones que pueden estar instaladas a la vez, con datos separados: la **diaria** ("SaveYourTime L") y la de **prueba** ("syt dev"). En la de prueba, el retraso de 24 h (RF-50) dura 1 minuto. |
| RF-86 | Cada merge a `main` corre los tests, compila la versión diaria firmada y la publica como Release en GitHub con número de versión. Si los tests fallan, no se publica nada. |
| RF-87 | El script `install.sh` baja el último Release y lo instala en el celular por USB. |
| RF-88 | Sin cable, la versión diaria se puede instalar o actualizar bajando el APK del Release desde el navegador del celular. |

---

## 4. Requisitos no funcionales

| ID | Requisito |
|---|---|
| RNF-01 | **Rendimiento:** el launcher debe abrirse en menos de 300 ms al tocar el botón de inicio. |
| RNF-02 | **Latencia de bloqueo:** la pantalla de bloqueo debe aparecer siempre que un objetivo bloqueado pasa a primer plano. Lo que importa es que bloquee, no la velocidad: una demora de alrededor de un segundo es aceptable. La fluidez se le exige al launcher (RNF-01). |
| RNF-03 | **Batería:** el servicio de control no debe hacer sondeo continuo. Debe reaccionar a eventos de accesibilidad y usar alarmas para los cambios de franja. |
| RNF-04 | **Persistencia:** el servicio debe sobrevivir a reinicios del dispositivo y reactivarse al arrancar. |
| RNF-05 | **Privacidad:** todos los datos (notificaciones, razones, estadísticas) se guardan solo en el dispositivo. La app no solicita permiso de Internet y desactiva la copia de seguridad automática de Android ([ADR 0004](adr/0004-sin-copia-de-seguridad-de-android.md)). |
| RNF-06 | **Fiabilidad:** si algún permiso necesario está revocado, la pantalla Principal (o Configuración, mientras no exista el launcher) muestra un aviso visible. |
| RNF-07 | **Mantenibilidad:** código en Kotlin y en inglés, con los nombres de [CONTEXT.md](../CONTEXT.md). El motor de reglas vive en un módulo sin dependencias de Android ([ADR 0003](adr/0003-motor-de-reglas-en-modulo-kotlin-puro.md)). |
| RNF-08 | **Observabilidad:** ningún error se descarta en silencio. Todo `catch` registra la excepción en el log con su componente. |
| RNF-09 | **Robustez del log:** una falla del propio sistema de log nunca debe cerrar la app. |

---

## 5. Permisos y servicios de Android

| Permiso / servicio | Para qué | Cómo se otorga |
|---|---|---|
| Categoría `HOME` en el manifest | Ser launcher | Elegir la app como inicio predeterminado |
| `QUERY_ALL_PACKAGES` | Listar apps instaladas | Automático (sideload) |
| `AccessibilityService` | Detectar la app en primer plano, leer la URL de Chrome | Manual: habilitar configuración restringida + Accesibilidad |
| `NotificationListenerService` | Filtrar notificaciones (fase 3) | Manual: Ajustes → Acceso a notificaciones |
| `RECEIVE_BOOT_COMPLETED` | Reprogramar alarmas al reiniciar | Automático |
| `USE_EXACT_ALARM` | Cambios de franja puntuales (ver `docs/adr/0007`) | Automático en Android 13 |

El estado de DND se lee sin ningún permiso especial, a confirmar en el dispositivo durante la fase 1.

El primer arranque incluye un asistente que guía el otorgamiento de cada permiso que necesita la fase en curso.

---

## 6. Modelo de datos (Room / SQLite)

| Entidad | Campos principales |
|---|---|
| `AppConfig` | packageName, isFavorite, favoriteOrder, notificationLevel |
| `Rule` | id, name, type, isActive, parámetros (JSON: franjas y días) |
| `RuleTarget` | ruleId, targetType (app/dominio), targetValue |
| `ManualBlock` | id, targets, startedAt, endsAt |
| `ReasonPrompt` | targetType, targetValue |
| `Reason` | id, targetType, targetValue, text, timestamp |
| `FilteredNotification` | id, packageName, title, text, timestamp |
| `PendingChange` | id, description, payload, appliesAt |
| `UndoableChange` | id, previousState, expiresAt |
| `BlockedAttempt` | id, targetType, targetValue, timestamp, causa (regla o bloqueo manual) |

---

## 7. Stack técnico

- **Lenguaje:** Kotlin
- **Interfaz:** Jetpack Compose
- **Persistencia:** Room
- **Tareas en segundo plano:** AlarmManager + WorkManager
- **Build:** Gradle (wrapper), `minSdk 33`, dos módulos (motor de reglas y app)
- **Publicación:** GitHub Actions y GitHub Releases
- **Entorno:** VS Code + extensión Kotlin (JetBrains), SDK por línea de comandos, `adb`

---

## 8. Plan de entregas

| Fase | Contenido | Requisitos |
|---|---|---|
| **1. Control** | Publicación desde `main`, scripts, log, crashes y reporte; Configuración básica, servicio de accesibilidad, motor de reglas, pantalla de bloqueo, Chrome, razones, DND y, al final de la fase, cambios con retraso | RF-04, RF-25 a RF-28, RF-32 a RF-43, RF-46, RF-47, RF-50 a RF-52, RF-57 a RF-64, RF-69 a RF-75, RF-78 a RF-88 |
| **2. Launcher** | Navegación, fondo, pantalla Principal con estadísticas, favoritas, Todas las apps | RF-01 a RF-15, RF-76, RF-77 |
| **3. Notificaciones** | Listener, niveles por app, pantalla de filtradas | RF-17 a RF-24 |
| **4. Extras** | Historial, pantalla de diagnóstico completa | RF-48, RF-49, RF-65 a RF-68 |

Durante la fase 1 se sigue usando el launcher actual: el servicio de control funciona con cualquiera. Hasta que exista la pantalla de diagnóstico, "Generar reporte" está en Configuración.

---

## 9. Fuera de alcance (v1)

- Granularidad de notificaciones por canal o por palabra clave. Se evaluará después de la v1.
- Impedir la desinstalación (Device Admin).
- Bloqueo en navegadores distintos de Chrome (se bloquean como apps).
- Sincronización o respaldo en la nube.
- Widgets de Android dentro del launcher.
- Pantalla de desbloqueo de Android (PIN, huella, notificaciones con el celular bloqueado): la app no la reemplaza ni la modifica. El launcher aparece después de desbloquear.
- Videos y links que se abren dentro de otras apps (ej. el navegador interno de Instagram): se bloquea la app que los contiene, no su contenido.
- Exportar o importar reglas e historial.
- Actualización automática de la app.

---

## 10. Riesgos

| Riesgo | Mitigación |
|---|---|
| La notificación suena o aparece un instante antes de ser cancelada | Silenciar manualmente esas apps en Ajustes de Android (supuesto 2.4) |
| Cambios de Chrome rompen la lectura de la URL | Identificar la barra por varios métodos y registrar fallos |
| La pantalla de bloqueo tarda en aparecer y se alcanza a ver la app | Medido en el moto g52 (versión de prueba): de 200 a 310 ms con syt ya en marcha, y de 1,1 a 1,4 s en el primer bloqueo después de que la app arranca. Se acepta (RNF-02). Si se llegara a poder usar la app antes del bloqueo, revisar el [ADR 0002](adr/0002-pantalla-de-bloqueo-como-activity.md) |
| Se pierde la clave de firma y no se puede actualizar la app | Guardar una copia fuera del repo |
| StayFree, que también usa accesibilidad, bloquea las mismas apps y confunde las pruebas | No ponerle límites sobre las apps que se prueban |
| Android detiene el servicio por batería | Excluir la app de la optimización de batería en el asistente inicial |
| El tiempo de uso no coincide con Bienestar digital | Aceptado como aproximación: syt cuenta por su cuenta, sin permiso de Acceso a uso, y no suma lo que pasa mientras Android tiene cerrado su proceso |
