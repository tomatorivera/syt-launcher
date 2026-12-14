# La pantalla de bloqueo es una Activity, no una capa flotante

Al detectar un objetivo bloqueado, el servicio de accesibilidad abre una Activity propia encima, en lugar de dibujar una capa flotante (overlay) sobre la app. Así la app bloqueada queda en pausa en vez de seguir funcionando debajo, y la pantalla para escribir la razón, que usa el mismo mecanismo, maneja el teclado sin trabajo extra.

## Consequences

Abrir una Activity puede tardar más que mostrar una capa. Hay que medirlo temprano en el moto g52 contra el límite de 500 ms (RNF-02); si no se cumple, se revisa esta decisión.
