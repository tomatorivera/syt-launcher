# Room con esquema exportado y migraciones obligatorias

Los datos de la app (reglas, objetivos, franjas, intentos bloqueados y lo que sigue) viven en una base Room. El esquema de cada versión se exporta al repo (`app/schemas/`), y desde la primera versión toda modificación del esquema lleva su migración con un test que usa el ayudante de Room. Nunca se usa la migración destructiva (`fallbackToDestructiveMigration`): la app se usa a diario y perder las reglas no es aceptable.

## Consequences

Cambiar una tabla cuesta escribir y probar una migración, y el esquema exportado se commitea junto con el cambio. A cambio, una versión nueva nunca borra la configuración del usuario, y la revisión de código ve el cambio de esquema como un diff. La base no entra en copias de seguridad de Android (ver ADR 0004).
