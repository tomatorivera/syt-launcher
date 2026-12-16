# La pantalla de bloqueo es una Activity, no una capa flotante

Al detectar un objetivo bloqueado, el servicio de accesibilidad abre una Activity propia encima, en lugar de dibujar una capa flotante (overlay) sobre la app. Así la app bloqueada queda en pausa en vez de seguir funcionando debajo, y la pantalla para escribir la razón, que usa el mismo mecanismo, maneja el teclado sin trabajo extra.

## Consequences

Abrir una Activity puede tardar más que mostrar una capa. Medido en el moto g52 con la versión de prueba (PR #37): de 200 a 310 ms con syt ya en marcha, y de 1,1 a 1,4 s en el primer bloqueo después de que la app arranca. La decisión se mantiene: lo que importa es que la app quede bloqueada, no la velocidad (RNF-02). Solo se revisa si se llegara a poder usar la app antes de que aparezca el bloqueo.
