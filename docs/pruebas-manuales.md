# Pruebas manuales

Pruebas hechas en un celular real: moto g52 con Android 13, con la versión de prueba ("syt dev"). Los tests automáticos no están acá: corren en la PC antes de integrar cada cambio.

- **Hecha por:** "usuario" es a mano; "comando" es por `adb`, con los comandos de [Pruebas por comando](desarrollo.md#pruebas-por-comando).
- **Resultado:** ✅ se obtuvo lo esperado, ⚠️ en parte, ❌ no se obtuvo, ⏳ sin probar.
- **Último commit:** el de la versión instalada la última vez que se hizo la prueba. Si después cambió esa parte de la app, hay que repetirla.

Al repetir una prueba se actualizan su resultado y su commit; una prueba nueva se agrega en su sección. No se anotan datos privados (mensajes, contactos, PIN).

## Lo que no salió como se esperaba o falta

| Prueba | Qué pasa |
|---|---|
| [L2](#l2-apertura-en-frío) | En frío tarda más de 300 ms en la versión de prueba. Falta medirla en la versión diaria. |
| [R4](#r4-pedido-de-razón-desde-recientes) | Instagram se ve entre 0,7 y 1 s antes de la pantalla de razón. |
| [N7](#n7-abrir-una-notificación-filtrada) | El link de una descarga de Chrome abre el selector de Android. Se acepta. |
| [D7](#d7-rescatar-el-celular-con-rescuesh) | Falta probar que saque a syt de accesibilidad, ahora que el servicio existe. |
| [P1](#p1-cambio-de-hora-o-de-zona-horaria) | No se prueba en el celular, por decisión del usuario. |
| [P2](#p2-rediseño) | La versión 1.0.0 salió con el rediseño sin probar en el celular. Hay que repetir las pruebas de pantallas. |

## Bloqueo

### B1. Bloquear una app
- **Procedimiento:** cargar una regla "Bloquear en" para Instagram, de 00:00 a 23:59, y abrirla 10 veces.
- **Esperado:** las 10 veces aparece la pantalla de bloqueo y se guarda un solo intento por apertura.
- **Resultado:** ✅ 10 de 10, con 10 intentos. Tarda de 206 a 310 ms, y de 1,1 a 1,4 s en el primer bloqueo después de que syt arranca. En la primera ronda (`1d9dd29`) contaba dos intentos por apertura; se corrigió.
- **Último commit:** `066fa72` (15/12/2026, comando).

### B2. Crear y usar una regla desde Configuración
- **Procedimiento:** crear una regla, cerrar la app y volver; abrir la app bloqueada desde el launcher, desde recientes y desde una notificación; desactivar, activar y borrar la regla.
- **Esperado:** la regla se conserva, bloquea en los tres casos sin que la app se vea ni se escuche debajo, y cada cambio se respeta.
- **Resultado:** ✅
- **Último commit:** `066fa72` (15/12/2026, usuario).

### B3. Aviso con el servicio de control apagado
- **Procedimiento:** apagar el servicio en Accesibilidad, abrir Configuración y generar un reporte.
- **Esperado:** se ve el aviso y el reporte dice que el servicio está desactivado.
- **Resultado:** ✅
- **Último commit:** `066fa72` (15/12/2026, usuario).

### B4. Regla "Permitir solo en"
- **Procedimiento:** cargar una regla que permite Instagram en una franja; abrirla fuera y dentro de la franja.
- **Esperado:** fuera, bloquea y dice cuándo se libera; dentro, abre.
- **Resultado:** ✅
- **Último commit:** `4b28499` (15/12/2026, comando).

### B5. Días y franjas que cruzan la medianoche
- **Procedimiento:** un martes a las 20:30, cargar tres reglas: permitir de 23:00 a 09:00 los martes, permitir solo los miércoles, y bloquear de 20:00 a 02:00 los martes.
- **Esperado:** la hora en que se libera es, en orden: hoy 23:00, mañana 10:00 y mañana 02:00.
- **Resultado:** ✅
- **Último commit:** `4b28499` (15/12/2026, comando).

### B6. Empieza una franja con la app abierta
- **Procedimiento:** dejar Instagram abierto y esperar a que empiece su bloqueo.
- **Esperado:** la pantalla de bloqueo aparece sola a la hora exacta.
- **Resultado:** ✅ Apareció 84 ms después de la alarma.
- **Último commit:** `4b28499` (15/12/2026, comando).

### B7. Editor de regla y optimización de batería
- **Procedimiento:** usar el editor (tipo, días, resumen y validación), aceptar el aviso de batería y generar un reporte.
- **Esperado:** el resumen coincide con lo elegido, los errores se avisan, y el reporte muestra alarmas exactas permitidas, optimización desactivada y la próxima reevaluación.
- **Resultado:** ✅
- **Último commit:** `4b28499` (15/12/2026, usuario).

### B8. Las apps esenciales nunca se bloquean
- **Procedimiento:** cargar una regla y un bloqueo manual sobre el Teléfono; comparar las esenciales del reporte con las apps predeterminadas de Android.
- **Esperado:** el Teléfono abre, el bloqueo manual se rechaza y el reporte incluye teléfono, mensajes, inicio, Ajustes y syt.
- **Resultado:** ✅
- **Último commit:** `f39ed3a` (15/12/2026, comando).

### B9. Bloqueo manual
- **Procedimiento:** bloquear Instagram unos minutos, extenderlo, y abrirla durante el bloqueo y después.
- **Esperado:** la pantalla dice "Bloqueo manual" y a qué hora se libera; al terminar, Instagram abre.
- **Resultado:** ✅
- **Último commit:** `f39ed3a` (15/12/2026, comando y usuario).

### B10. Cancelar un bloqueo manual recién creado
- **Procedimiento:** crear uno desde la pantalla y tocar "Cancelar" dentro del margen.
- **Esperado:** el bloqueo desaparece y la app abre.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### B11. Regla "No molestar"
- **Procedimiento:** cargar la regla para Instagram; prender y apagar No molestar por comando (en sus tres modos) y desde el panel rápido.
- **Esperado:** bloquea solo mientras está activo, y la pantalla lo dice como causa.
- **Resultado:** ✅
- **Último commit:** `27b0b51` (16/12/2026, comando y usuario).

### B12. Bloquear un sitio en Chrome
- **Procedimiento:** con youtube.com bloqueado, entrar 10 veces por link y también en incógnito, desde una búsqueda y desde otra app. Escribir "youtube" en la barra sin entrar.
- **Esperado:** bloquea siempre, una sola evaluación por entrada; escribir en la barra no dispara nada.
- **Resultado:** ✅ Tarda de 0,55 a 1,3 s, y se acepta. En la primera ronda (`601d4d3`) cada entrada se evaluaba dos veces; se corrigió.
- **Último commit:** `27b0b51` (16/12/2026, comando y usuario).

### B13. "Abrir pestaña nueva"
- **Procedimiento:** tocar ese botón en la pantalla de bloqueo de un sitio.
- **Esperado:** se abre una pestaña en blanco, sin volver al sitio bloqueado.
- **Resultado:** ✅
- **Último commit:** `27b0b51` (16/12/2026, comando y usuario).

### B14. Privacidad de los sitios visitados
- **Procedimiento:** con el modo detallado activo, visitar dos sitios sin bloquear y buscar sus nombres en el log.
- **Esperado:** no aparecen.
- **Resultado:** ✅
- **Último commit:** `601d4d3` (16/12/2026, comando).

### B15. Seguir bloqueando después de reiniciar
- **Procedimiento:** reiniciar el celular con un cambio que vence mientras está apagado; después, sin abrir syt, abrir una app bloqueada.
- **Esperado:** el servicio arranca solo, aplica el cambio vencido y bloquea.
- **Resultado:** ✅ El primer desbloqueo después de reiniciar no se cuenta. Se acepta.
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### B16. Seguir funcionando después de actualizar
- **Procedimiento:** instalar una versión nueva encima, sin abrir syt.
- **Esperado:** la próxima reevaluación queda programada.
- **Resultado:** ✅ El aviso de Android llegó unos 5 minutos tarde por la cola del sistema.
- **Último commit:** `4b28499` (15/12/2026, comando).

### B17. App del banco con el servicio activo
- **Procedimiento:** activar el servicio de control y entrar a la app del banco.
- **Esperado:** deja entrar.
- **Resultado:** ✅ El 28/12, con una versión anterior, no había dejado. No se encontró la causa ni se pudo reproducir.
- **Último commit:** `40e4cc2` (29/12/2026, usuario).

## Cambios con retraso

### C1. Borrar una regla queda pendiente
- **Procedimiento:** pedir el borrado de una regla, abrir la app bloqueada enseguida y esperar el plazo (1 minuto en la versión de prueba).
- **Esperado:** sigue bloqueando hasta que se cumple el plazo; ahí se borra.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### C2. Cancelar un cambio pendiente
- **Procedimiento:** borrar una regla desde la pantalla y tocar "Cancelar cambio" antes del plazo.
- **Esperado:** se ve la cuenta regresiva, y la regla sigue después del plazo.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### C3. Deshacer un cambio que endurece
- **Procedimiento:** sumarle objetivos a una regla y tocar "Deshacer".
- **Esperado:** el cambio se aplica al instante y, al deshacer, la regla queda como antes.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### C4. Plazo con la pantalla apagada
- **Procedimiento:** pedir un cambio, apagar la pantalla y esperar. Repetir forzando el modo de reposo de Android.
- **Esperado:** se aplica a tiempo.
- **Resultado:** ✅ Con menos de 0,2 s de demora. No se confirmó que el reposo siguiera activo al cumplirse el plazo.
- **Último commit:** `ad02c8d` (29/12/2026, comando).

## Pedido de razón

### R1. Validar la razón
- **Procedimiento:** marcar Instagram, abrirla, escribir "aaaaa" y después una razón de 58 caracteres.
- **Esperado:** rechaza la primera; con la segunda entra.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### R2. Cuándo vuelve a pedirla
- **Procedimiento:** con la razón aceptada, salir unos segundos y volver; después salir más de 5 minutos y volver.
- **Esperado:** la primera vez no pide razón; la segunda sí.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### R3. Pedido de razón en un sitio
- **Procedimiento:** marcar youtube.com, entrar con Chrome, dar una razón, salir y volver enseguida.
- **Esperado:** pide razón al entrar, vuelve a Chrome y no la repite.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### R4. Pedido de razón desde recientes
- **Procedimiento:** entrar a Instagram desde recientes y con el gesto de cambio rápido, con syt y con Before Launcher como inicio.
- **Esperado:** aparece la pantalla de razón, y vuelve a pedirla si se sale sin contestar.
- **Resultado:** ⚠️ Aparece siempre, pero Instagram queda adelante entre 0,7 y 1 s, y recientes muestra su miniatura. Salir sin contestar y volver no se pudo comprobar con syt como inicio.
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### R5. Salir de la pantalla de razón
- **Procedimiento:** usar atrás, el gesto de atrás, "Volver al inicio" y, en un sitio, "Abrir pestaña nueva".
- **Esperado:** nunca se entra sin dar una razón.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

## Launcher

### L1. Volver al inicio
- **Procedimiento:** con syt como inicio, tocar el botón de inicio 10 veces desde Chrome. Repetir con una foto de 12 MP de fondo.
- **Esperado:** se abre en menos de 300 ms.
- **Resultado:** ✅ De 40 a 67 ms; una sola vez, 173 ms.
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### L2. Apertura en frío
- **Procedimiento:** forzar el cierre de syt y tocar el botón de inicio.
- **Esperado:** se abre en menos de 300 ms.
- **Resultado:** ⚠️ De 888 a 947 ms en la versión de prueba, y de 537 a 650 ms precompilada. Esa versión es más lenta que la diaria, donde falta medirlo.
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### L3. Fluidez al deslizar
- **Procedimiento:** deslizar 32 veces entre las tres pantallas y mirar los cuadros demorados.
- **Esperado:** se mueve sin trabas.
- **Resultado:** ⚠️ De 6 a 7,5 % de cuadros demorados precompilada y 11 % sin precompilar. No se había fijado un límite; falta medirlo en la versión diaria.
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### L4. Favoritas y menú de pulsación larga
- **Procedimiento:** agregar, ordenar y quitar favoritas; abrir "Información de la app".
- **Esperado:** cada acción se refleja en Principal y se abre la pantalla de Android.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### L5. App bloqueada con syt como inicio
- **Procedimiento:** abrir una app bloqueada, volver al inicio y abrirla otra vez, tres veces en total.
- **Esperado:** bloquea las tres.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### L6. Contador de desbloqueos
- **Procedimiento:** bloquear y desbloquear el celular tres veces.
- **Esperado:** el contador suma 3.
- **Resultado:** ✅ De 0 a 3. Con `ad02c8d` se quedaba en 0; se corrigió.
- **Último commit:** `40e4cc2` (29/12/2026, comando).

### L7. Tiempo de uso
- **Procedimiento:** dejar la pantalla prendida 4 minutos sin tocarla, apagarla unos minutos y cerrar syt a la fuerza.
- **Esperado:** suma todo el tiempo con pantalla prendida, nada con la pantalla apagada, y no se pierde al cerrar syt.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### L8. Syt sigue siendo el inicio después de un crash
- **Procedimiento:** provocar un crash con syt como inicio.
- **Esperado:** syt avisa del crash al volver a abrirse.
- **Resultado:** ✅ Avisa. Además, Android olvida cuál era la app de inicio y hay que elegirla de nuevo; se acepta porque lo decide Android.
- **Último commit:** `ad02c8d` (29/12/2026, comando).

## Notificaciones

### N1. Los tres niveles
- **Procedimiento:** publicar notificaciones de prueba con la app en Normal, Filtrada e Ignorada.
- **Esperado:** la normal queda en el panel; la filtrada sale del panel y se guarda; la ignorada sale y no se guarda. El log no tiene títulos ni textos.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### N2. Elección inicial de qué apps notifican
- **Procedimiento:** abrir la elección, cambiar marcas, salir, cerrar syt a la fuerza, volver y confirmar.
- **Esperado:** vienen marcadas Teléfono, Mensajes, Reloj y Ajustes; las marcas se conservan; al confirmar no se mueve ninguna notificación de las marcadas, y la elección no se vuelve a ofrecer.
- **Resultado:** ✅
- **Último commit:** `68f8e34` (29/12/2026, comando).

### N3. Filtradas por defecto
- **Procedimiento:** después de confirmar, mirar el panel con notificaciones de apps sin marcar y del sistema.
- **Esperado:** las de apps sin marcar se filtran; las del sistema quedan.
- **Resultado:** ✅
- **Último commit:** `68f8e34` (29/12/2026, comando).

### N4. Cambiar el nivel de una app
- **Procedimiento:** pasar una app a Normal y cancelar el cambio; pasar otra a Filtrada y deshacer.
- **Esperado:** pasar a Normal queda pendiente; filtrar es inmediato y se puede deshacer.
- **Resultado:** ✅
- **Último commit:** `68f8e34` (29/12/2026, comando).

### N5. Varios mensajes de un mismo chat de WhatsApp
- **Procedimiento:** con WhatsApp en Filtrada, mandar cuatro mensajes al chat propio; descartar la fila y mandar otro.
- **Esperado:** una sola fila con los cuatro, en orden y sin repetir; nada de WhatsApp en el panel.
- **Resultado:** ✅ Con `ad02c8d` solo quedaba el último mensaje; se corrigió. Después de descartar, el mensaje nuevo trajo de vuelta los anteriores.
- **Último commit:** `68f8e34` (29/12/2026, comando).

### N6. Grupos y descargas en curso
- **Procedimiento:** publicar notificaciones agrupadas, bajar dos archivos con Chrome y mirar una descarga en curso.
- **Esperado:** se guarda una fila por notificación, sin el resumen del grupo; la descarga en curso queda en el panel.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### N7. Abrir una notificación filtrada
- **Procedimiento:** tocar filas de WhatsApp, de Chrome y de una app que ya no se puede abrir, también después de cerrar syt a la fuerza.
- **Esperado:** abre el contenido o, si no se puede, la app, y la fila sale de la lista. Si nada se puede abrir, avisa y la fila queda.
- **Resultado:** ✅ WhatsApp abre el chat correcto. El link de una descarga abre el selector "Abrir con" de Android; no es una forma de saltear un bloqueo y se acepta.
- **Último commit:** `68f8e34` para WhatsApp, `ad02c8d` para el resto (29/12/2026, comando).

### N8. Notificación de una app bloqueada
- **Procedimiento:** tocar la fila de una app bloqueada y la de una que pide razón.
- **Esperado:** aparece la pantalla que corresponde y la fila queda en la lista.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### N9. Descartar y vencer
- **Procedimiento:** descartar una fila; después envejecer las guardadas 8 días.
- **Esperado:** se va solo la descartada; las vencidas se borran.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### N10. Una notificación filtrada no llega a verse
- **Procedimiento:** con syt dev como única versión que escucha las notificaciones y WhatsApp Business en Filtrada, recibir 3 mensajes separados por unos segundos. Medir con el registro de eventos de Android y mirar la barra de estado.
- **Esperado:** no aparece el ícono ni se mueven los demás, y los mensajes quedan en las filtradas.
- **Resultado:** ✅ 3 de 3. El mensaje y el resumen de su grupo salen juntos, unos 380 ms después de enviados (en la 1.1.0 el resumen tardaba 1,25 s). Si otra versión de syt escucha a la vez, los demás íconos se mueven. Sin probar: muchos mensajes de golpe.
- **Último commit:** `391c739` (30/12/2026, comando y usuario).

## Diagnóstico, historial y herramientas

### D1. Asistente de permisos
- **Procedimiento:** borrar los datos de syt dev, abrirla, saltear los pasos y volver a abrir el asistente desde Diagnóstico.
- **Esperado:** muestra solo lo que falta. En Diagnóstico, el servicio pasa de "Falta" a "Activo" sin salir de la pantalla.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### D2. Crash guardado y aviso
- **Procedimiento:** provocar un crash y abrir syt; ver el log en Diagnóstico.
- **Esperado:** queda guardado con hora y detalle, aparece el aviso y desde ahí se llega al reporte. El log muestra el error, se despliega y se filtra.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### D3. Reporte y log
- **Procedimiento:** usar Copiar, Compartir, Modo detallado, Borrar log y el botón de crash de prueba.
- **Esperado:** cada uno hace lo que dice.
- **Resultado:** ✅
- **Último commit:** `fe1bbe7` (14/12/2026, usuario).

### D4. Historial semanal
- **Procedimiento:** comparar los intentos guardados con los de la pantalla; filtrar por app y pasar a la semana anterior.
- **Esperado:** los números coinciden y las razones aparecen.
- **Resultado:** ✅
- **Último commit:** `ad02c8d` (29/12/2026, comando).

### D5. Log en la PC al instalar
- **Procedimiento:** instalar con `./build.sh` y mirar `adb logcat -s syt-dev`.
- **Esperado:** aparece el arranque de la app, igual que en su archivo de log.
- **Resultado:** ✅
- **Último commit:** `fe1bbe7` (14/12/2026, comando).

### D6. Ver el log con `logs.sh`
- **Procedimiento:** correrlo con `-o`, con `--daily`, con un celular inexistente y con una opción inválida.
- **Esperado:** muestra y guarda el log; en los errores avisa y termina con un código distinto de 0.
- **Resultado:** ✅
- **Último commit:** `1c49ce2` (14/12/2026, comando).

### D7. Rescatar el celular con `rescue.sh`
- **Procedimiento:** correrlo dos veces.
- **Esperado:** vuelve al launcher de Motorola, saca a syt de accesibilidad y no toca los servicios de otras apps.
- **Resultado:** ⚠️ Lo del launcher y las otras apps, sí. Sacar a syt de accesibilidad no se pudo probar porque el servicio todavía no existía; lo cubren los tests del script.
- **Último commit:** `326fb87` (14/12/2026, comando).

## Sin probar

### P1. Cambio de hora o de zona horaria
- **Procedimiento:** cambiar la hora o la zona del celular con una regla activa.
- **Esperado:** la próxima reevaluación se recalcula.
- **Resultado:** ⏳ No se prueba en el celular, por decisión del usuario. Lo cubre un test automático.

### P2. Rediseño
- **Procedimiento:** recorrer todas las pantallas y compararlas con el diseño; repetir L1, L2 y L3.
- **Esperado:** se ven como el diseño, con los íconos en blanco y negro y la hora en el formato de Android, y el launcher sigue igual de rápido.
- **Resultado:** ⏳ Publicado en la 1.0.0 con tests e imágenes de cada pantalla, sin probarlo en el celular, por decisión del usuario.
