# Los cambios se clasifican comparando lo que bloquean

## Contexto

Un cambio que afloja tiene que esperar 24 horas (RF-50). Decidirlo con una lista de ediciones ("borrar afloja", "agregar una app endurece") falla en silencio: una regla "Permitir solo en" nueva suma tiempo libre si ya había otra, un cambio puede ser mixto (RF-83) y cada tipo de regla nuevo obliga a extender la lista.

## Decisión

Una función pura del motor compara las restricciones de antes y después: afloja si algún objetivo, en algún minuto de la semana y con No molestar activo o no, deja de estar bloqueado; si deja de pedir razón; o si baja el mínimo de caracteres. Usa el mismo código que decide los bloqueos. En vez de los 10.080 minutos mira solo los inicios y fines de franja, que son los únicos momentos en que algo cambia.

Además, un cambio solo se aplica al instante si tampoco afloja sobre los estados a los que se puede llegar sin esperar por él: con los cambios pendientes aplicados (o no) y con los cambios del margen deshechos (o no). Sin esto, una regla que hoy no cambia nada, pedida al instante, sumaría tiempo libre antes de sus 24 horas. Ante la duda, el cambio espera.

Las combinaciones posibles crecen exponencialmente con los pendientes y los deshaceres, así que no se prueban una por una: lo que bloquea un objetivo en un minuto es lo más fuerte de lo que dice cada regla por separado (bloquear le gana a permitir, y permitir a negar fuera de franja), y cada pendiente o deshacer cambia una sola regla. Alcanza con saber qué versiones puede tener cada regla. La respuesta es exacta y no hay tope de cambios relacionados. Las reglas, los pedidos de razón y el mínimo no se afectan entre sí, así que cada uno se mira solo con los de su clase.

Dentro del margen de un cambio que endureció, un pedido que afloja lo que rige se aplica al instante si no queda más flojo que el estado anterior a ese cambio, con la misma comparación y las mismas alternativas. Para eso pueden estar abiertos varios márgenes de una misma entidad: otro cambio que endurece no los reemplaza ni los alarga, y lo que se toma de vuelta no abre uno nuevo. Se cierran los que ya no tienen nada que devolver, los que devolverían algo más estricto en unas cosas y más flojo en otras que lo que quedó, y todos cuando se aplica un cambio que esperó. La pantalla ofrece deshacer uno por entidad: el más viejo, que es el que llega más atrás. En un bloqueo manual ofrece primero el último, y después el anterior, para que deshacer una extensión no borre el bloqueo entero; la regla de qué queda abierto es la misma. No hace falta guardar nada nuevo: los márgenes ya guardan cómo revertir.

El margen de una regla editada sigue abierto aunque después se la borre sin esperar: deshacerlo la devuelve. Por eso esa versión cuenta como alcanzable al decidir sobre las demás reglas. Borrarla con un cambio que esperó cierra sus márgenes, y no vuelve.

Un pedido sobre algo con un cambio en espera toma su lugar en la misma transacción: si pide lo que rige, lo cancela; si pide lo que ya espera, no reinicia el plazo; si no, el nuevo espera sus 24 horas completas.

Deshacer devuelve la entidad completa como estaba antes del cambio, aunque después se haya editado sin cambiar lo que bloquea (por ejemplo, las franjas de una regla desactivada). Si no, esa edición volvería con la regla y aflojaría sin esperar.

Los plazos se guardan como instantes, no como hora local, para que un cambio de zona horaria no los acorte. Cambiar el reloj no se defiende (ADR 0001).

## Consecuencias

- Las reglas nuevas o los tipos nuevos quedan clasificados sin tocar la clasificación.
- A veces un cambio que hoy endurece queda pendiente, por lo que ya está pendiente o se puede deshacer.
- Las apps esenciales no se tienen en cuenta: cambian solas, así que sacar una de una regla cuenta como aflojar.
