# Alarmas exactas con `USE_EXACT_ALARM`

Los cambios de franja se detectan con una alarma exacta (`setExactAndAllowWhileIdle`), no con sondeo (RNF-03). Para eso la app declara `USE_EXACT_ALARM`, que Android 13 otorga solo y el usuario no puede revocar, en lugar de `SCHEDULE_EXACT_ALARM`, que es un permiso especial que el usuario puede desactivar desde Ajustes y que habría que pedir a mano.

`USE_EXACT_ALARM` está pensado para apps de alarma y calendario, y la Play Store restringe quién puede declararlo. syt se instala por sideload (ADR 0005), así que esa política no le aplica.

## Consequences

No hay un permiso manual que pueda quedar desactivado y dejar sin efecto los bloqueos por franja: el estado de las alarmas exactas igual se muestra en el reporte, para verlo si algo falla. A cambio, si algún día syt se publicara en la Play Store habría que revisar esta decisión, porque la tienda podría rechazar el permiso.
