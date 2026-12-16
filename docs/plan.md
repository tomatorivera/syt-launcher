# Plan de acción

Orden en el que se construyen las funciones. Cada fase es chica y deja algo que se puede probar en el celular. Las fases marcadas con **→ main** cierran una iteración que se publica como versión diaria.

Los detalles de cada función están en el [SRS](SRS-launcher.md). Cada fase se convierte en un spec y sus tickets cuando llega su turno (ver [workflow.md](agents/workflow.md)).

## Etapa 1 — Control

Mientras dura esta etapa se sigue usando el launcher actual.

1. **Diagnóstico.** Log propio, captura de crashes, botón "Generar reporte" y scripts `logs.sh` y `rescue.sh`.
2. **Primer bloqueo.** Detección de la app en primer plano y regla "Bloquear en" con franjas. La pantalla de bloqueo aparece al abrir la app. Incluye la medición de los 500 ms. **→ main**
3. **Motor de reglas completo.** "Permitir solo en" con franjas que se suman, días de la semana, franjas que cruzan la medianoche y varias reglas a la vez. Se reevalúa cuando empieza o termina una franja, y sigue funcionando después de reiniciar el celular.
4. **Bloqueo manual y apps esenciales.**
5. **No molestar.** Regla que bloquea mientras DND está activo.
6. **Sitios en Chrome.** Dominios y subdominios, también en incógnito, con "Abrir pestaña nueva". **→ main**
7. **Pedido de razón.** Para apps y dominios, con ingresos de 5 minutos, validación del texto y guardado.
8. **Cambios con retraso.** Lo que afloja espera 24 h, con lista de cambios pendientes, cuenta regresiva y margen de 10 minutos para deshacer. **→ main** (desde acá la app se puede usar en serio)

## Etapa 2 — Launcher

1. **Ser launcher.** Pantalla Principal con la hora y las favoritas, Todas las apps en orden alfabético, apps bloqueadas atenuadas y menú de pulsación larga.
2. **Estadísticas.** Desbloqueos y tiempo de uso del día. Los avisos de crash y de permisos faltantes pasan a la pantalla Principal.
3. **Fondo de pantalla.** **→ main**

## Etapa 3 — Notificaciones

1. **Niveles por app.** Normal, Filtrada o Ignorada, sacando del panel las que corresponda.
2. **Pantalla de filtradas.** Tercera pantalla del launcher, con descartar, abrir y borrado automático. **→ main**

## Etapa 4 — Extras

1. **Historial.** Razones e intentos bloqueados, por objetivo y por semana.
2. **Diagnóstico completo.** Estado de permisos y servicios, bloqueos de este momento y visor del log.
3. **Escala de grises.** **→ main**
