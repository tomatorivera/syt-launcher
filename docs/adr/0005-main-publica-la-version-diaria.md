# Cada merge a main publica la versión diaria

Cada merge a `main` corre los tests, compila la app diaria firmada y la publica como Release en GitHub. La versión de prueba se compila en la PC y se instala como una app aparte, con datos separados, para que una prueba no afecte las reglas reales. La app no puede actualizarse sola porque no tiene permiso de Internet, así que la instalación es manual: por USB con `install.sh`, o bajando el APK desde el navegador del celular.

## Consequences

- Todas las versiones diarias deben firmarse con la misma clave. La clave va en los secretos de GitHub, con una copia fuera del repo: si se pierde, hay que desinstalar la app y se pierden las reglas y el historial.
- El repo es privado, así que para bajar el APK desde el celular hay que iniciar sesión en GitHub.
