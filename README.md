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

5. Ver los mensajes de la app en tiempo real:

   ```bash
   ./logs.sh
   ```

## Si algo falla

**Si la app deja el celular inutilizable (`./rescue.sh`).** Con el celular conectado por USB, desde la PC:

```bash
./rescue.sh
```

Desactiva el servicio de accesibilidad de la app (diaria y de prueba) sin tocar los de otras apps, y vuelve a poner el launcher de Motorola como pantalla de inicio. No desinstala la app ni borra datos, y se puede correr varias veces. Al final cuenta qué hizo.

## Versión diaria

Cada merge a `main` publica la versión diaria, "syt", como Release en GitHub, firmada con la clave de release.

- **Por USB:** `./install.sh` baja el último Release y lo instala. Necesita `gh` con sesión iniciada.
- **Sin cable:** desde el celular, entrar al repo en GitHub, ir a Releases y bajar el `.apk` del último.

La clave de firma está fuera del repo, en `~/.local/share/syt-launcher/`, y en los secretos del repo en GitHub. Hay que guardar una copia en otro lugar: si se pierde, la app no se puede actualizar y hay que reinstalarla perdiendo los datos.

## Flujo de trabajo

Ver [docs/agents/workflow.md](docs/agents/workflow.md).
