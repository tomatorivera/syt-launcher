# syt-launcher

Launcher personal para Android que reduce el uso impulsivo del celular: bloquea apps y sitios según reglas, o pide una razón antes de entrar.

## Language

El código se escribe en inglés. El nombre entre paréntesis es el que se usa en el código para cada término.

### Qué se controla

**Objetivo** (`Target`):
Una app o un dominio web sobre el que se puede aplicar un bloqueo o un pedido de razón. Una app y su sitio (Instagram e `instagram.com`) son dos objetivos distintos.
_Avoid_: Sitio o app controlada

**App esencial** (`EssentialApp`):
App que nunca puede ser objetivo de un bloqueo ni de un pedido de razón: Teléfono, Mensajes, Ajustes y el launcher.
_Avoid_: Excepción, whitelist

### Bloqueo

**Regla** (`Rule`):
Condición configurada por el usuario que bloquea un conjunto de objetivos mientras se cumple. Solo bloquea: pedir una razón no es una regla.
_Avoid_: Filtro, restricción

**Permitir solo en** (`AllowOnlyRule`):
Tipo de regla que bloquea sus objetivos salvo en sus franjas; los días sin franja quedan bloqueados enteros. Si un objetivo está en varias, alcanza con que una lo permita.

**Bloquear en** (`BlockDuringRule`):
Tipo de regla que bloquea sus objetivos durante sus franjas, aunque una regla "Permitir solo en" los permita.

**No molestar** (`DoNotDisturbRule`):
Tipo de regla que bloquea sus objetivos mientras el modo No molestar de Android está activo, aunque una regla "Permitir solo en" los permita.

**Bloqueo manual** (`ManualBlock`):
Bloqueo de una sola vez sobre un conjunto de objetivos, desde ahora hasta una hora elegida. No es una regla, y no puede cancelarse pasado el margen para deshacer.
_Avoid_: Regla manual

**Franja** (`TimeSlot`):
Rango horario diario, que puede cruzar la medianoche.
_Avoid_: Horario, intervalo

**Restricciones** (`Restrictions`):
Conjunto de reglas, bloqueos manuales y pedidos de razón que el motor evalúa para decidir si un objetivo está permitido o bloqueado.

**Intento bloqueado** (`BlockedAttempt`):
Cada vez que se muestra la pantalla de bloqueo: queda registrado con el objetivo, la hora y la causa.

**Bloqueo activo** (`ActiveBlock`):
Situación en la que un objetivo no puede usarse. Siempre tiene prioridad sobre el pedido de razón.

**Pantalla de bloqueo** (`BlockScreen`):
Pantalla propia que aparece al intentar usar un objetivo con un bloqueo activo. No es la pantalla de bloqueo de Android.
_Avoid_: Lock screen

### Razón

**Pedido de razón** (`ReasonPrompt`):
Marca fija de un objetivo, sin horarios, que exige escribir una razón en cada ingreso. Solo aparece cuando el objetivo está permitido: nunca levanta un bloqueo.
_Avoid_: Regla de razón

**Razón** (`Reason`):
Texto que el usuario escribe para justificar un ingreso.
_Avoid_: Motivo (es la causa de un bloqueo)

**Ingreso** (`Entry`):
Llegada a un objetivo después de más de 5 minutos fuera de él. Volver antes continúa el mismo ingreso. Con la pantalla apagada se considera que el usuario está fuera.
_Avoid_: Apertura, sesión

### Historial

**Historial** (`WeekHistory`):
Las razones escritas y la cantidad de intentos bloqueados de cada día, semana por semana (de lunes a domingo). Es de solo lectura.
_Avoid_: Estadísticas, registro (el log es el de diagnóstico)

### Notificaciones

**Nivel de notificación** (`NotificationLevel`):
Destino fijo de las notificaciones de una app, independiente de sus bloqueos. De más a menos visible: **Normal** (`Normal`) queda en el panel de Android, **Filtrada** (`Filtered`) solo aparece en la pantalla de filtradas e **Ignorada** (`Ignored`) se descarta. Una app sin nivel elegido está en el que rige por defecto: **Normal** hasta la elección inicial y **Filtrada** desde entonces (solo las apps con ícono de inicio; el resto y syt quedan en Normal). Desde la elección inicial, un nivel elegido se guarda aunque sea el que rige por defecto, y se conserva si la app pierde el ícono.
_Avoid_: Prioridad, importancia

**Elección inicial** (`InitialChoice`):
La única vez que el usuario marca de una vez qué apps notifican. Al confirmarla, el nivel por defecto pasa a ser Filtrada. Los niveles ya elegidos se conservan y no se puede repetir ni anular.
_Avoid_: Configuración inicial, asistente (es solo uno de los lugares donde se ofrece)

**Plazo de las filtradas** (`NotificationRetention`):
Días que se conserva una notificación filtrada, contados desde que syt la guardó; una actualización de la misma notificación lo reinicia. Cumplido el plazo se borra. No es una restricción: cambiarlo se aplica al instante.
_Avoid_: Vencimiento de la notificación (la hora que se muestra es la de publicación)

### Launcher

**Favorita** (`Favorite`):
App que el usuario eligió mostrar en la pantalla Principal, en el orden que él define.
_Avoid_: App fijada, acceso directo

**Uso del día** (`DayUsage`):
Tiempo de uso y desbloqueos desde la medianoche local, que la pantalla Principal muestra.
_Avoid_: Estadísticas, tiempo en pantalla

**Fondo** (`Wallpaper`):
Lo que la app muestra detrás de su texto: el fondo de pantalla del sistema o una imagen propia, oscurecido por el **velo** (`veil`).

### Cambios de configuración

**Cambio que afloja** (`LooseningChange`):
Cambio de configuración que reduce alguna restricción, aunque también sume otras. Se aplica completo 24 horas después de pedirlo.

**Cambio que endurece** (`TighteningChange`):
Cambio de configuración que suma restricciones sin reducir ninguna. Se aplica al instante.

**Cambio pendiente** (`PendingChange`):
Cambio que afloja y que todavía espera sus 24 horas. Puede cancelarse.

**Margen para deshacer** (`UndoWindow`):
Los 10 minutos posteriores a un cambio que endurece, en los que se puede volver al estado anterior sin esperar 24 horas, del todo o en parte. Varios cambios seguidos dejan varios márgenes abiertos, cada uno con su hora.
