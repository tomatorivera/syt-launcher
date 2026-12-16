# 0008. APIs públicas en vez de `RoleManager` para las apps esenciales

## Contexto

La spec de bloqueo manual y apps esenciales (#21) pide los titulares de los roles de teléfono, mensajes e inicio con `RoleManager`. `RoleManager.getRoleHolders` es una API de sistema (`@SystemApi`, exige `MANAGE_ROLE_HOLDERS`) y no está en el SDK público: una app común no puede llamarla, y llamarla por reflexión sería un workaround.

## Decisión

Se usan las APIs públicas que devuelven los mismos titulares:

- Teléfono: `TelecomManager.getDefaultDialerPackage()`.
- Mensajes: `Telephony.Sms.getDefaultSmsPackage()`.
- Inicio: la resolución del intent `MAIN` con categoría `HOME` (`PackageManager.resolveActivity`).
- Ajustes: la resolución de `Settings.ACTION_SETTINGS`.

Para que la resolución vea esas apps se declaran los `<queries>` correspondientes, sin pedir `QUERY_ALL_PACKAGES`.

## Consecuencias

- El resultado coincide con `adb shell cmd role get-role-holders`, que es como se verifica en el celular.
- Si alguna vez hace falta otro rol sin API pública equivalente, se decide en un ADR nuevo.
