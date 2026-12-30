![SaveYourTime L: ¿Para qué entrás?](assets/banner.png)

[![Última versión](https://img.shields.io/github/v/release/tomatorivera/syt-launcher?label=versi%C3%B3n&labelColor=1a1a1a&color=ededed)](https://github.com/tomatorivera/syt-launcher/releases/latest)
[![Android 13 o superior](https://img.shields.io/badge/Android-13%2B-ededed?logo=android&logoColor=white&labelColor=1a1a1a)](#instalar)
[![Sin permiso de Internet](https://img.shields.io/badge/Internet-sin%20permiso-ededed?labelColor=1a1a1a)](#privacidad)
[![Licencia GPL-3.0](https://img.shields.io/github/license/tomatorivera/syt-launcher?label=licencia&labelColor=1a1a1a&color=ededed)](LICENSE)

Un launcher para Android que ayuda a usar menos el celular por impulso, sobre todo el scroll al despertar y antes de dormir. Bloquea apps y sitios en los horarios que elijas, o te pregunta para qué querés entrar. Visibiliza aquellos malos hábitos que llevamos a cabo de manera automática y agrega fricción a los mismos, en fin, conceptos que leí en libros.

*An Android 13+ launcher that helps you cut down on impulsive scrolling: it blocks apps and sites on a schedule, or asks why you want to open them. No Internet permission. The app and its docs are in Spanish. Make the bad habits you do on autopilot visible and add friction to them—basically, concepts I've read in books.*

> **Esto es un SIDE PROJECT.** No tengo sólidos conocimientos en desarrollo para Android, pero la app me resultó útil y quería compartirla. Cualquier buen samaritano está invitado a colaborar.

## Qué hace

- **Bloquea por reglas:** en ciertos horarios, siempre salvo en ciertos horarios, o mientras No molestar está activo.
- **Bloquea en el momento:** elegís apps y una hora de fin, hasta 24 horas.
- **Pide una razón** antes de entrar a las apps y sitios que marques, y guarda lo que escribiste.
- **Hace esperar los cambios que aflojan:** borrar una regla o permitir más tarda 24 horas. Lo que endurece se aplica al instante y se puede deshacer durante 10 minutos.
- **Filtra notificaciones:** solo llegan las de las apps que elijas; las demás esperan en una pantalla aparte.
- **Reemplaza la pantalla de inicio** por una simple: la hora, tus apps favoritas, y los desbloqueos y el tiempo de uso del día.

El bloqueo funciona sin importar desde dónde se abra la app: el launcher, recientes, una notificación o un link.

## Privacidad

La app no pide permiso de Internet, así que no puede enviar tus datos por la red. No tiene cuentas, anuncios ni analíticas. Las reglas, las razones y las notificaciones filtradas quedan en el celular.

Para funcionar pide permisos sensibles:

| Permiso | Para qué |
|---|---|
| Accesibilidad | Saber qué app está en pantalla y, en Chrome, leer la barra de direcciones para reconocer el sitio |
| Acceso a notificaciones | Sacar del panel las de las apps filtradas y guardarlas |
| Exclusión de la optimización de batería | Que Android no detenga el control |
| Pantalla de inicio | Ser el launcher |

## Instalar

1. Desde el celular, bajar el `.apk` del [último Release](../../releases/latest) y abrirlo. Android va a pedir permiso para instalar apps de esa fuente.
2. Abrir la app y seguir el asistente de permisos.
3. Si Android no deja activar la accesibilidad, entrar a la información de la app, tocar el menú de tres puntos y elegir **Permitir configuración restringida**.

La app no se actualiza sola: para pasar a una versión nueva, se instala el APK encima y se conservan los datos.

## Antes de usarla

- Al ser un launcher desarrollado para uso personal, se probó en un solo celular, un moto g52 con Android 13. En otros puede fallar.
- Un bloqueo no se puede saltear desde la app: es a propósito. Teléfono, Mensajes y Ajustes nunca se bloquean.
- Siempre se puede desactivar el servicio desde los Ajustes de Android o desinstalar la app.
- Los sitios se controlan solo en Chrome. Los otros navegadores se pueden bloquear como apps.
- Está solo en español.

Si algo sale mal, `./rescue.sh` desactiva el control desde una PC por USB sin borrar datos. También vuelve a poner el launcher de fábrica, pero solo en celulares Motorola.

## Desarrollo

Cómo compilar, probar y publicar: [docs/desarrollo.md](docs/desarrollo.md). También están los [requisitos](docs/SRS-launcher.md), el [vocabulario](CONTEXT.md) y las [decisiones técnicas](docs/adr/).

Para reportar un problema, abrí un issue. El reporte de Configuración → Diagnóstico ayuda mucho, pero **revisalo antes de pegarlo**: el issue es público.

## Licencia

[GPL-3.0](LICENSE). Copyright (C) 2026 tomatorivera.

Los íconos son de [Lucide](https://lucide.dev), con [su propia licencia](app/src/main/assets/licenses/lucide.txt).
