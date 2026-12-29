# syt-launcher

Launcher personal para Android que busca reducir el uso impulsivo del celular, en especial el scroll en redes sociales al despertar y antes de dormir.

Tiene dos partes en un mismo APK:

- **Launcher:** reemplaza la pantalla de inicio. Muestra estadísticas de uso, las apps favoritas y las notificaciones filtradas.
- **Servicio de control:** bloquea apps y sitios según reglas, o pide una razón antes de entrar, sin importar desde dónde se abran.

Todos los datos quedan en el dispositivo: la app no pide permiso de Internet.

Los requisitos completos están en [docs/SRS-launcher.md](docs/SRS-launcher.md).

## Cómo probarlo

Requisitos:

- Celular con Android 13 o superior
- JDK y Android SDK por línea de comandos, con `adb` (no hace falta Android Studio)

Pasos:

1. En el celular, activar las **Opciones de desarrollador** y la **Depuración por USB**.
2. Conectarlo por USB, aceptar el aviso de depuración y verificar que aparezca:

   ```bash
   adb devices
   ```

3. Compilar e instalar. Si falla, la salida completa queda en `build-error.txt`:

   ```bash
   ./build.sh
   ```

4. Abrir la app, seguir el asistente de permisos y elegirla como pantalla de inicio. Para habilitar el servicio de accesibilidad, antes hay que permitir la "configuración restringida" desde la info de la app.
   `build.sh` instala la versión de prueba, "syt dev" (ícono verde), que convive con la diaria.

5. Ver los mensajes de la app en tiempo real (ver [Si algo falla](#si-algo-falla)):

   ```bash
   ./logs.sh
   ```

## Si algo falla

**Generar el reporte.** En la app, abrir Configuración, "Abrir diagnóstico", y tocar "Generar reporte". El reporte es un texto con la versión, el celular, la configuración, el último crash y las últimas 500 líneas del log (con "Incluir el log completo" se manda todo). "Copiar" lo deja en el portapapeles para pegarlo en el chat; "Compartir" lo manda como archivo `.txt`. Si la app se cerró sola, Configuración lo avisa arriba de todo y el aviso lleva al reporte. "Modo detallado" suma más detalle al log y "Borrar log" empieza de cero.

La pantalla de diagnóstico muestra además el estado de cada permiso y servicio (con su ajuste), qué está bloqueado en este momento y por qué, y las últimas 200 entradas del log, filtrables por nivel y componente (tocar una entrada despliega su stack trace).

**Ver el log en vivo (`./logs.sh`).** Con el celular conectado por USB, muestra en la terminal los mensajes de la app y los errores de `AndroidRuntime`, que son los crashes de cualquier app del celular (no solo de esta). Si hay más de un dispositivo conectado, hay que elegir uno con `ANDROID_SERIAL=<serial> ./logs.sh`:

```bash
./logs.sh                  # versión de prueba ("syt dev")
./logs.sh --daily          # versión diaria ("SaveYourTime L")
./logs.sh -o salida.txt    # además guarda lo que muestra en un archivo
```

**Si la app deja el celular inutilizable (`./rescue.sh`).** Con el celular conectado por USB, desde la PC:

```bash
./rescue.sh
```

Desactiva el servicio de accesibilidad de la app (diaria y de prueba) sin tocar los de otras apps, y vuelve a poner el launcher de Motorola como pantalla de inicio. No desinstala la app ni borra datos, y se puede correr varias veces. Al final cuenta qué hizo.

## Pruebas por comando

Solo la versión de prueba ("syt dev") tiene un receptor para cargar y borrar reglas, bloqueos manuales y pedidos de razón, fijar niveles de notificación y confirmar la elección inicial, desde la PC, sin tocar la pantalla. Está protegido con el permiso `android.permission.DUMP`, que tiene `adb shell` y ninguna app común. La versión diaria no lo incluye.

Cargar una regla (activa). El formato es `nombre;objetivo,objetivo;franja,franja[;tipo]`. Un objetivo es un paquete, o un sitio escrito `site:youtube.com` (se normaliza como en la app: sin esquema, `www.` ni ruta). Cada franja es `HH:mm-HH:mm` (cruza la medianoche si el fin es anterior al inicio), con días opcionales después de `@` separados por `+` (`mon`, `tue`, `wed`, `thu`, `fri`, `sat`, `sun`; sin días vale todos). El tipo es `block` ("Bloquear en", por defecto), `allow` ("Permitir solo en") o `dnd` ("No molestar", que no tiene franjas: la parte de las franjas queda vacía):

```bash
adb shell am broadcast -a tomatorivera.syt.launcher.ADD_RULE -p tomatorivera.syt.launcher.dev \
    --es rule "'Noche;com.instagram.android;00:00-23:59'"
```

"Permitir solo en" Instagram de 23:00 a 09:00 los viernes y sábados, y de 13:00 a 14:00 los domingos:

```bash
adb shell am broadcast -a tomatorivera.syt.launcher.ADD_RULE -p tomatorivera.syt.launcher.dev \
    --es rule "'Noches;com.instagram.android;23:00-09:00@fri+sat,13:00-14:00@sun;allow'"
```

Regla "No molestar" para Instagram (bloquea mientras DND esté activo). Para probarla, `cmd notification set_dnd` prende y apaga DND (`priority`, `alarms`, `none` y `off`; antes guardar el estado con `adb shell settings get global zen_mode` y restaurarlo al terminar):

```bash
adb shell am broadcast -a tomatorivera.syt.launcher.ADD_RULE -p tomatorivera.syt.launcher.dev \
    --es rule "'Foco;com.instagram.android;;dnd'"
adb shell cmd notification set_dnd priority   # bloquea; "off" libera
```

Bloquear un sitio (y sus subdominios) junto con la app de YouTube, de 00:00 a 23:59:

```bash
adb shell am broadcast -a tomatorivera.syt.launcher.ADD_RULE -p tomatorivera.syt.launcher.dev \
    --es rule "'Sitios;com.google.android.youtube,site:youtube.com;00:00-23:59'"
```

Abrir una URL en Chrome (en el celular, para probar el bloqueo de sitios; `-a ...VIEW` con el paquete de Chrome, y el link se abre en la pestaña actual):

```bash
adb shell am start -a android.intent.action.VIEW -d https://m.youtube.com com.android.chrome
```

Borrar todas las reglas:

```bash
adb shell am broadcast -a tomatorivera.syt.launcher.CLEAR_RULES -p tomatorivera.syt.launcher.dev
```

Pedir el borrado de todas las reglas como lo hace la pantalla: lo que afloja queda pendiente (en la versión de prueba, 1 minuto):

```bash
adb shell am broadcast -a tomatorivera.syt.launcher.REQUEST_DELETE_RULES -p tomatorivera.syt.launcher.dev
```

Crear un bloqueo manual. El formato es `objetivo,objetivo;minutos` (los objetivos como en las reglas, por ejemplo `site:youtube.com`): empieza ya y termina dentro de esos minutos (como mucho 1440). Se valida igual que desde la pantalla, así que rechaza las apps esenciales. Instagram, 2 minutos:

```bash
adb shell am broadcast -a tomatorivera.syt.launcher.ADD_MANUAL_BLOCK -p tomatorivera.syt.launcher.dev \
    --es block "'com.instagram.android;2'"
```

Borrar todos los bloqueos manuales (la app no tiene forma de cancelarlos; esto es solo para pruebas):

```bash
adb shell am broadcast -a tomatorivera.syt.launcher.CLEAR_MANUAL_BLOCKS -p tomatorivera.syt.launcher.dev
```

Marcar objetivos con pedido de razón (`objetivo,objetivo`, como en las reglas; rechaza las apps esenciales), cambiar el mínimo de caracteres (10 a 500) y quitar todas las marcas (las razones guardadas no se borran):

```bash
adb shell am broadcast -a tomatorivera.syt.launcher.ADD_REASON_PROMPT -p tomatorivera.syt.launcher.dev \
    --es targets "'com.instagram.android,site:youtube.com'"
adb shell am broadcast -a tomatorivera.syt.launcher.SET_MIN_REASON_LENGTH -p tomatorivera.syt.launcher.dev --ei length 20
adb shell am broadcast -a tomatorivera.syt.launcher.CLEAR_REASON_PROMPTS -p tomatorivera.syt.launcher.dev
```

Fijar el nivel de notificación de una app sin espera (`paquete;normal|filtered|ignored`; rechaza a la propia syt):

```bash
adb shell am broadcast -a tomatorivera.syt.launcher.SET_NOTIFICATION_LEVEL -p tomatorivera.syt.launcher.dev \
    --es level "'com.android.shell;filtered'"
```

Envejecer las notificaciones filtradas guardadas tantos días, para probar el vencimiento sin tocar el reloj (las que pasan el plazo elegido se borran):

```bash
adb shell am broadcast -a tomatorivera.syt.launcher.AGE_NOTIFICATIONS -p tomatorivera.syt.launcher.dev --ei days 8
```

Confirmar la elección inicial de qué apps notifican, como la pantalla (una sola vez; los paquetes separados por comas, o `"''"` para ninguna). Desde entonces las apps sin nivel propio son Filtradas, salvo las que no tienen ícono (por ejemplo, `com.android.shell`, con lo que `cmd notification post` sigue llegando):

```bash
adb shell am broadcast -a tomatorivera.syt.launcher.CONFIRM_NOTIFICATION_CHOICE -p tomatorivera.syt.launcher.dev \
    --es apps "'com.google.android.dialer,com.google.android.deskclock'"
```

Volver a como si no se hubiera confirmado (solo en la versión de prueba). No devuelve al panel lo que ya se filtró:

```bash
adb shell am broadcast -a tomatorivera.syt.launcher.FORGET_NOTIFICATION_CHOICE -p tomatorivera.syt.launcher.dev
```

Para probar el filtrado, dar el acceso a las notificaciones (y retirarlo al terminar), publicar una como `com.android.shell` y mirar el panel y la base (copiada a la PC con su `-wal`):

```bash
adb shell cmd notification allow_listener tomatorivera.syt.launcher.dev/tomatorivera.syt.launcher.NotificationService
adb shell "cmd notification post -t Titulo prueba Texto"
adb shell "dumpsys notification --noredact | grep 'pkg=com.android.shell'"
for f in syt.db syt.db-wal; do adb exec-out run-as tomatorivera.syt.launcher.dev cat databases/$f > /tmp/$f; done
sqlite3 /tmp/syt.db 'SELECT packageName, title, text FROM filtered_notifications'
rm -f /tmp/syt.db /tmp/syt.db-wal /tmp/syt.db-shm  # la copia tiene textos privados
adb shell cmd notification disallow_listener tomatorivera.syt.launcher.dev/tomatorivera.syt.launcher.NotificationService
```

`ADD_RULE` no rechaza las apps esenciales a propósito: sirve para cargar una regla "vieja" con el Teléfono y comprobar que el motor la ignora y deja un `WARN` en el log.

El resultado ("rule 1 saved", "invalid rule: ...", "manual block 1 saved until ...") sale en `Broadcast completed: data=...` y en el log (`./logs.sh`). Las fases siguientes suman acá lo que agreguen.

Ver la cuenta del día de la versión de prueba (desbloqueos y tiempo de uso):

```bash
adb shell run-as tomatorivera.syt.launcher.dev cat shared_prefs/day_usage.xml
```

## Versión diaria

Cada merge a `main` publica la versión diaria, "SaveYourTime L", como Release en GitHub, firmada con la clave de release.

- **Por USB:** `./install.sh` baja el último Release y lo instala. Necesita `gh` con sesión iniciada.
- **Sin cable:** desde el celular, entrar al repo en GitHub, ir a Releases y bajar el `.apk` del último.

La clave de firma está fuera del repo, en `~/.local/share/syt-launcher/`, y en los secretos del repo en GitHub. Hay que guardar una copia en otro lugar: si se pierde, la app no se puede actualizar y hay que reinstalarla perdiendo los datos.

## Flujo de trabajo

El proyecto lo hacen una persona y varios agentes de IA. [Cómo trabajamos](docs/como-trabajamos.md) lo explica, [las pruebas manuales](docs/pruebas-manuales.md) muestran qué se probó en el celular, y las reglas que siguen los agentes están en [docs/agents/workflow.md](docs/agents/workflow.md).
