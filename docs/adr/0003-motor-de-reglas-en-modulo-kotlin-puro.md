# El motor de reglas vive en un módulo de Kotlin puro

El proyecto tiene dos módulos de Gradle: uno con la lógica de reglas, razones y cambios, sin ninguna dependencia de Android, y otro con la app (interfaz, servicios y base de datos). Los casos difíciles, como franjas que cruzan la medianoche, días de la semana y reglas superpuestas, se prueban así en la PC en segundos y sin celular. El costo es mantener la separación: la hora actual, el estado de No molestar y los datos guardados le llegan al motor como parámetros.
