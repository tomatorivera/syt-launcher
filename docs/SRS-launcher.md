# SRS — Launcher personal anti-scroll

**Versión:** 1.1 (agrega registro de errores y diagnóstico, sección 3.13)
**Fecha:** 14/12/2026
**Plataforma:** Android 13 (API 33), Motorola
**Uso:** personal, instalación directa (sideload), sin publicación en Play Store

---

## 1. Introducción

### 1.1 Propósito
Este documento define los requisitos de un launcher Android personalizado. Su objetivo es reducir el uso impulsivo del celular, en especial el scroll en redes sociales al despertar y antes de dormir. La idea es correr ese uso a horarios elegidos conscientemente.

### 1.2 Alcance
La app tiene dos componentes en un mismo APK:

1. **Launcher (interfaz):** reemplaza la pantalla de inicio de Android. Muestra estadísticas de uso, las apps elegidas, el resto de las apps con fricción y una bandeja de notificaciones filtradas.
2. **Servicio de control (cumplimiento):** aplica bloqueos y pedidos de razón sin importar desde dónde se abra la app (launcher, recientes, notificaciones, links, otras apps).

> **Principio de diseño:** el launcher es solo una puerta de entrada. El bloqueo real lo hace el servicio de control, porque Android permite abrir apps por muchas otras vías.

### 1.3 Definiciones

| Término | Significado |
|---|---|
| **App controlada** | App sobre la que aplica al menos una regla de bloqueo o de razón |
| **Regla** | Disparador + duración/franjas + conjunto de apps o dominios afectados |
| **Franja** | Rango horario diario (ej. 13:00–14:00) |
| **Bloqueo activo** | Estado en el que una app controlada no puede usarse |
| **Pantalla de bloqueo** | Pantalla propia que se muestra al intentar abrir una app bloqueada |
| **Permiso temporal** | Ventana de uso habilitada tras dar una razón válida |
| **Cambio que afloja** | Cualquier cambio de configuración que reduce restricciones |
| **DND** | Modo No molestar de Android |

---

## 2. Descripción general

### 2.1 Problema
- Apertura de apps sin motivo, por hábito.
- Scroll prolongado al despertar y antes de dormir.
- Acceso a YouTube a través de Chrome.

### 2.2 Usuario
Único usuario: el dueño del dispositivo. No hay vía de escape para emergencias. Las urgencias reales (llamadas, contactos prioritarios, WhatsApp Business) ya están cubiertas por la configuración de No molestar de Android y no dependen de esta app.

### 2.3 Restricciones
- Android 13 como versión mínima y objetivo de pruebas.
- Instalación por sideload: el servicio de accesibilidad requiere habilitar la "configuración restringida" desde la info de la app.
- Desarrollo sin Android Studio: VS Code, SDK por línea de comandos, Gradle y pruebas en el dispositivo físico vía `adb`.
- Entorno de desarrollo: Ubuntu + Hyprland, 16 GB de RAM.

### 2.4 Supuestos
- El usuario acepta que la app no puede impedir su propia desinstalación. El objetivo es que desactivarla cueste más que el impulso.
- El usuario silencia manualmente, desde los ajustes de Android, las notificaciones de las apps de nivel "Filtrada" o "Ignorada", para evitar sonido o aparición momentánea antes de que la app las intercepte.

---

## 3. Requisitos funcionales

### 3.1 Estructura de navegación

| ID | Requisito |
|---|---|
| RF-01 | La app se registra como launcher (pantalla de inicio) de Android. |
| RF-02 | El launcher tiene tres pantallas navegables por deslizamiento horizontal: **Principal → Todas las apps → Notificaciones filtradas**. |
| RF-03 | El botón de inicio de Android siempre vuelve a la pantalla Principal. |
| RF-04 | Existe una pantalla de **Configuración**, accesible desde la pantalla Principal mediante un gesto deliberado (ej. pulsación larga sobre la hora). |

### 3.2 Fondo de pantalla

| ID | Requisito |
|---|---|
| RF-05 | El usuario puede elegir entre usar el fondo del sistema o una imagen propia, seleccionada con el selector de fotos de Android. |
| RF-06 | El texto sobre el fondo debe mantenerse legible (ej. velo oscuro configurable). |

### 3.3 Pantalla Principal

| ID | Requisito |
|---|---|
| RF-07 | Muestra arriba la **hora actual**. |
| RF-08 | Muestra la **cantidad de desbloqueos del día**. |
| RF-09 | Muestra el **tiempo de uso del día** (horas y minutos). |
| RF-10 | Debajo, muestra como **lista de texto** las apps marcadas como favoritas por el usuario, en el orden que él defina. |
| RF-11 | Las estadísticas se calculan desde la medianoche local. |

### 3.4 Pantalla Todas las apps

| ID | Requisito |
|---|---|
| RF-12 | Lista todas las apps instaladas que no son favoritas. |
| RF-13 | Orden alfabético fijo. **No** se ordena por uso reciente ni frecuencia. |
| RF-14 | **No** hay búsqueda ni filtro. |
| RF-15 | Solo texto, sin íconos. |
| RF-16 | Opcional y configurable: retraso de unos segundos antes de abrir una app desde esta pantalla. |

### 3.5 Notificaciones

#### 3.5.1 Niveles por app

| Nivel | Panel de Android | Pantalla de filtradas | Uso previsto |
|---|---|---|---|
| **Normal** (por defecto) | Sí | No | WhatsApp, llamadas, apps útiles |
| **Filtrada** | No | Sí, en silencio | Instagram, Facebook, X |
| **Ignorada** | No | No | Pinterest, promociones |

| ID | Requisito |
|---|---|
| RF-17 | El usuario asigna un nivel a cada app desde Configuración. Por defecto, todas son "Normal". |
| RF-18 | Las notificaciones de apps "Filtradas" se eliminan del panel de Android y se guardan en la base local. |
| RF-19 | Las notificaciones de apps "Ignoradas" se eliminan del panel de Android y **no** se guardan. |
| RF-20 | Las notificaciones persistentes que el sistema no permite cancelar se dejan intactas. |

#### 3.5.2 Pantalla Notificaciones filtradas

| ID | Requisito |
|---|---|
| RF-21 | Muestra las notificaciones filtradas guardadas, de la más reciente a la más antigua, con app, título, texto y hora. |
| RF-22 | Permite descartar una notificación o todas. |
| RF-23 | Tocar una notificación intenta abrir la app de origen. Esta apertura **pasa por las reglas de bloqueo y de razón** como cualquier otra. |
| RF-24 | Las notificaciones guardadas se eliminan solas después de un plazo configurable (por defecto, 7 días). |

### 3.6 Motor de reglas de bloqueo

#### 3.6.1 Tipos de regla

| Tipo | Descripción | Ejemplo |
|---|---|---|
| **Permitir solo en** | Bloqueado todo el día salvo en las franjas definidas | Instagram solo 13–14 y 19–20 |
| **Bloquear en** | Libre todo el día salvo en las franjas definidas | X bloqueada 23–09 |
| **Al despertar** (dinámica) | Bloquea durante N minutos desde el primer desbloqueo tras un período de inactividad nocturno | Redes bloqueadas 45 min al despertar |
| **Bloqueo manual** | Bloquea desde ahora hasta una hora elegida | Bloquear redes hasta las 18:00 |
| **No molestar** | Bloquea mientras DND esté activo | Siempre activa sobre apps marcadas |

| ID | Requisito |
|---|---|
| RF-25 | Cada regla define: nombre, tipo, apps y/o dominios afectados, franjas o duración, y estado (activa/inactiva). |
| RF-26 | Pueden coexistir varias reglas. Una app puede estar en varias reglas. |
| RF-27 | Las franjas pueden cruzar la medianoche (ej. 23:00–09:00). |
| RF-28 | Las franjas pueden variar por día de la semana (opcional; por defecto, todos los días). |

#### 3.6.2 Regla "Al despertar"

| ID | Requisito |
|---|---|
| RF-29 | Se considera "despertar" el primer desbloqueo que ocurre después de **≥ X horas sin desbloqueos** (por defecto, 3 h), dentro de una ventana horaria configurable (por defecto, 04:00–11:00). |
| RF-30 | Al detectarse, se inicia un bloqueo de N minutos (por defecto, 45) sobre las apps de la regla. |
| RF-31 | Se dispara como máximo una vez por día. |

#### 3.6.3 Regla de No molestar

| ID | Requisito |
|---|---|
| RF-32 | Mientras DND esté activo (manual o por horario de Android), las apps marcadas como controladas por DND quedan bloqueadas. |
| RF-33 | DND tiene prioridad sobre las franjas permitidas de cualquier regla "Permitir solo en". |

#### 3.6.4 Evaluación

Una app o dominio está **bloqueado** si se cumple cualquiera de estas condiciones:

```
bloqueada = DND_activo
         O regla "Bloquear en" dentro de franja
         O regla "Permitir solo en" fuera de franja
         O regla "Al despertar" en curso
         O bloqueo manual en curso
```

| ID | Requisito |
|---|---|
| RF-34 | La evaluación se hace cada vez que una app controlada pasa a primer plano y periódicamente mientras siga en primer plano. Si una franja de bloqueo empieza durante el uso, la app se cierra. |

### 3.7 Pantalla de bloqueo

| ID | Requisito |
|---|---|
| RF-35 | Al intentar abrir una app o dominio bloqueado, se muestra una pantalla propia con el nombre de la app, el motivo (qué regla la bloquea) y cuándo se libera. |
| RF-36 | La pantalla de bloqueo solo permite volver al inicio. No hay botón para saltear el bloqueo. |
| RF-37 | Si varias reglas bloquean a la vez, se muestra la liberación más lejana. |

### 3.8 Bloqueo de sitios web

| ID | Requisito |
|---|---|
| RF-38 | Las reglas pueden incluir dominios (ej. `youtube.com`). |
| RF-39 | El servicio lee la barra de direcciones de Chrome. Si coincide con un dominio bloqueado, incluyendo subdominios como `m.youtube.com`, muestra la pantalla de bloqueo. Funciona también en incógnito. |
| RF-40 | Otros navegadores instalados deben bloquearse como apps, porque se consideran una puerta trasera. Esto se documenta en la Configuración. |

### 3.9 Razón antes de entrar

| ID | Requisito |
|---|---|
| RF-41 | El usuario marca qué apps exigen una razón antes de abrirse. |
| RF-42 | Al abrir una de esas apps se muestra una pantalla que exige escribir una razón de **mínimo 50 caracteres**. No hay forma de saltearla. |
| RF-43 | Validación básica: se rechazan textos con caracteres repetidos en exceso (ej. `aaaa…`), sin espacios, o idénticos a una razón ya usada en el día. |
| RF-44 | Tras la razón, el usuario elige la duración del permiso temporal (ej. 5, 10 o 15 minutos). |
| RF-45 | Al terminar el permiso temporal, la app se cierra y volver a entrar exige una nueva razón. |
| RF-46 | Cada razón se guarda con fecha, hora, app y duración elegida. |
| RF-47 | Si la app está bloqueada por una regla, se muestra la pantalla de bloqueo; **no** se ofrece la opción de dar una razón. El bloqueo tiene prioridad. |

### 3.10 Historial y revisión

| ID | Requisito |
|---|---|
| RF-48 | Pantalla (dentro de Configuración) con el historial de razones, filtrable por app y por semana. |
| RF-49 | Muestra la cantidad de intentos de abrir apps bloqueadas por día. |

### 3.11 Protección contra autoboicot

| ID | Requisito |
|---|---|
| RF-50 | **Cambios que aflojan con retraso:** todo cambio que reduce restricciones queda pendiente durante 24 h antes de aplicarse. Ejemplos: borrar o desactivar una regla, sacar apps, achicar franjas de bloqueo, ampliar franjas permitidas, bajar el mínimo de caracteres, cambiar una app de "Filtrada" a "Normal". |
| RF-51 | Los cambios que endurecen restricciones se aplican al instante. |
| RF-52 | Los cambios pendientes se ven en una lista con cuenta regresiva y pueden cancelarse en cualquier momento. |
| RF-53 | Mientras haya cualquier bloqueo activo, el servicio impide acceder, en la medida de lo posible, a las pantallas de Ajustes de Android que permitirían desactivarlo: accesibilidad de esta app, launcher predeterminado e info de la app (forzar detención o desinstalar). Este requisito es de "mejor esfuerzo": depende de la detección de pantallas de Ajustes y puede requerir ajustes según la versión del sistema. |

### 3.12 Escala de grises

| ID | Requisito |
|---|---|
| RF-54 | El usuario puede definir franjas horarias en las que la pantalla pasa a escala de grises. |
| RF-55 | Requiere otorgar una sola vez, vía ADB, el permiso `WRITE_SECURE_SETTINGS`. Si no está otorgado, la función se muestra deshabilitada con las instrucciones. |
| RF-56 | La escala de grises también puede vincularse a DND activo (opcional). |

### 3.13 Registro de errores y diagnóstico

Objetivo: que el usuario, sin conocimientos de Android, pueda reportar cualquier falla con toda la información necesaria para corregirla, copiando y pegando un solo texto.

#### 3.13.1 Registro (log)

| ID | Requisito |
|---|---|
| RF-57 | La app mantiene un log propio en archivos locales, con niveles `ERROR`, `WARN`, `INFO` y `DEBUG`. |
| RF-58 | Cada entrada incluye: fecha y hora con milisegundos, nivel, componente (`Launcher`, `Reglas`, `Accesibilidad`, `Notificaciones`, `Alarmas`, `BD`, etc.), mensaje y, si hay excepción, el stack trace completo. |
| RF-59 | **Cierres inesperados (crashes):** un manejador global captura toda excepción no controlada, en cualquier componente (interfaz o servicios), y la guarda completa en el log antes de que la app se cierre. |
| RF-60 | Al volver a abrir la app después de un crash, la pantalla Principal muestra un aviso: "La app se cerró inesperadamente — ver reporte". |
| RF-61 | Se registran los eventos clave del funcionamiento: evaluación de reglas (qué app, qué reglas aplicaron, resultado), bloqueos mostrados, detección de despertar, cambios de DND, notificaciones interceptadas (solo app y nivel), alarmas programadas y disparadas, otorgamiento o revocación de permisos, arranque y detención de servicios. |
| RF-62 | **Modo detallado:** un interruptor en Configuración activa el nivel `DEBUG`. Por defecto se registra desde `INFO`. |
| RF-63 | **Rotación:** máximo 5 archivos de 1 MB cada uno. Al llenarse, se descarta el más antiguo. Los crashes se guardan aparte y se conservan los últimos 10. |
| RF-64 | **Privacidad en el log:** no se registran el contenido de las notificaciones (título ni texto) ni el texto de las razones. Solo app, nivel, longitud y resultado. |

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
| RF-70 | El reporte se puede **copiar al portapapeles** (para pegarlo en el chat) o **compartir como archivo** `.txt` mediante el menú de compartir de Android. Esto no requiere permiso de Internet. |
| RF-71 | Opción para incluir en el reporte el log completo en vez de las últimas líneas. |
| RF-72 | Botón para borrar el log. |

#### 3.13.4 Errores durante el desarrollo

| ID | Requisito |
|---|---|
| RF-73 | El proyecto incluye un script `logs.sh` que, con el celular conectado, muestra en la terminal solo los mensajes de esta app desde `adb logcat`, y opcionalmente los guarda en un archivo. |
| RF-74 | El proyecto incluye un script `build.sh` que compila e instala la app en el celular y, si falla, guarda la salida completa en `build-error.txt`, listo para pegar en el chat. |
| RF-75 | Todos los mensajes del log propio se envían también a `logcat` con un tag común, para que RF-73 los muestre en tiempo real. |

---

## 4. Requisitos no funcionales

| ID | Requisito |
|---|---|
| RNF-01 | **Rendimiento:** el launcher debe abrirse en menos de 300 ms al tocar el botón de inicio. |
| RNF-02 | **Latencia de bloqueo:** la pantalla de bloqueo debe aparecer en menos de 500 ms desde que la app bloqueada pasa a primer plano. |
| RNF-03 | **Batería:** el servicio de control no debe hacer sondeo continuo. Debe reaccionar a eventos de accesibilidad y usar alarmas para los cambios de franja. |
| RNF-04 | **Persistencia:** el servicio debe sobrevivir a reinicios del dispositivo y reactivarse al arrancar. |
| RNF-05 | **Privacidad:** todos los datos (notificaciones, razones, estadísticas) se guardan solo en el dispositivo. La app no solicita permiso de Internet. |
| RNF-06 | **Fiabilidad:** si algún permiso necesario está revocado, la pantalla Principal muestra un aviso visible. |
| RNF-07 | **Mantenibilidad:** código en Kotlin, con separación clara entre interfaz, motor de reglas y servicios. |
| RNF-08 | **Observabilidad:** ningún error se descarta en silencio. Todo `catch` registra la excepción en el log con su componente. |
| RNF-09 | **Robustez del log:** una falla del propio sistema de log nunca debe cerrar la app. |

---

## 5. Permisos y servicios de Android

| Permiso / servicio | Para qué | Cómo se otorga |
|---|---|---|
| Categoría `HOME` en el manifest | Ser launcher | Elegir la app como inicio predeterminado |
| `QUERY_ALL_PACKAGES` | Listar apps instaladas | Automático (sideload) |
| `PACKAGE_USAGE_STATS` | Desbloqueos, tiempo de uso, detección de despertar | Manual: Ajustes → Acceso a uso |
| `AccessibilityService` | Detectar la app en primer plano, leer la URL de Chrome, bloquear Ajustes | Manual: habilitar configuración restringida + Accesibilidad |
| `NotificationListenerService` | Filtrar notificaciones y detectar cambios de DND | Manual: Ajustes → Acceso a notificaciones |
| `RECEIVE_BOOT_COMPLETED` | Reprogramar alarmas al reiniciar | Automático |
| `SCHEDULE_EXACT_ALARM` | Cambios de franja puntuales | Manual en Android 13 |
| `WRITE_SECURE_SETTINGS` | Escala de grises | Una vez vía `adb shell pm grant` |

El primer arranque incluye un asistente que guía el otorgamiento de cada permiso.

---

## 6. Modelo de datos (Room / SQLite)

| Entidad | Campos principales |
|---|---|
| `AppConfig` | packageName, esFavorita, ordenFavorita, nivelNotificacion, requiereRazon, controladaPorDND |
| `Regla` | id, nombre, tipo, activa, parámetros (JSON: franjas, días, duración, umbral de inactividad, ventana horaria) |
| `ReglaObjetivo` | reglaId, tipoObjetivo (app/dominio), valor |
| `BloqueoManual` | id, objetivos, hasta |
| `PermisoTemporal` | packageName, hasta |
| `Razon` | id, packageName, texto, timestamp, duracionMin |
| `NotificacionFiltrada` | id, packageName, titulo, texto, timestamp |
| `CambioPendiente` | id, descripcion, payload, aplicaEn |
| `IntentoBloqueado` | id, objetivo, timestamp, reglaId |
| `EstadoDespertar` | fecha, disparado |

---

## 7. Stack técnico

- **Lenguaje:** Kotlin
- **Interfaz:** Jetpack Compose
- **Persistencia:** Room
- **Tareas en segundo plano:** AlarmManager + WorkManager
- **Build:** Gradle (wrapper), `minSdk 33`
- **Entorno:** VS Code + extensión Kotlin (JetBrains), SDK por línea de comandos, `adb`

---

## 8. Plan de entregas

| Fase | Contenido | Requisitos |
|---|---|---|
| **1. Launcher** | Sistema de log, crashes, reporte y scripts de desarrollo; navegación, fondo, pantalla Principal con estadísticas, favoritas, Todas las apps, Configuración básica | RF-01 a RF-16, RF-57 a RF-75 |
| **2. Control** | Servicio de accesibilidad, motor de reglas, pantalla de bloqueo, Chrome, razón antes de entrar, DND | RF-25 a RF-47 |
| **3. Notificaciones** | Listener, niveles por app, pantalla de filtradas | RF-17 a RF-24 |
| **4. Protección y extras** | Cambios con retraso, bloqueo de Ajustes, historial, escala de grises | RF-48 a RF-56 |

---

## 9. Fuera de alcance (v1)

- Granularidad de notificaciones por canal o por palabra clave. Se evaluará después de la v1.
- Impedir la desinstalación (Device Admin).
- Bloqueo en navegadores distintos de Chrome (se bloquean como apps).
- Sincronización o respaldo en la nube.
- Widgets de Android dentro del launcher.

---

## 10. Riesgos

| Riesgo | Mitigación |
|---|---|
| La notificación suena o aparece un instante antes de ser cancelada | Silenciar manualmente esas apps en Ajustes de Android (supuesto 2.4) |
| Cambios de Chrome rompen la lectura de la URL | Identificar la barra por varios métodos y registrar fallos |
| La detección de pantallas de Ajustes es frágil | RF-53 es de mejor esfuerzo; RF-50 (retraso de 24 h) es la defensa principal |
| Android detiene el servicio por batería | Excluir la app de la optimización de batería en el asistente inicial |
| El tiempo de uso no coincide con Bienestar digital | Aceptado; se documenta como aproximación |
