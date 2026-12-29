# Cómo trabajamos

Este proyecto lo hacen una persona y varios agentes de IA, con [Claude Code](https://claude.com/claude-code). La persona define qué quiere y prueba el resultado en su celular; los agentes diseñan, programan, revisan y prueban. Este documento cuenta cómo se organizan y qué aprendimos. Las reglas exactas que siguen los agentes están en [agents/workflow.md](agents/workflow.md).

## Quién hace qué

| Rol | Quién | Qué hace |
|---|---|---|
| Usuario | Una persona | Define el producto, decide lo que cambia la experiencia, prueba lo que necesita manos y ojos, y aprueba cada versión |
| Orquestador | La sesión principal (Opus) | Escribe las especificaciones, reparte el trabajo, decide qué se corrige, integra los PRs y responde por el resultado. No escribe el código de las funciones |
| Implementador | Agente Sonnet, dos a la vez como máximo | Desarrolla una especificación completa, con sus tests, y abre el PR. Nunca lo integra |
| Revisores | Dos agentes Opus | Uno compara el código con los estándares del repo; el otro, con la especificación |
| Probador | Agente Sonnet | Instala la app en el celular y hace las pruebas que se pueden hacer por comando |

Las decisiones técnicas las toman los agentes y quedan escritas en los [ADR](adr/). Al usuario se le pregunta por el producto, no por la arquitectura.

## El recorrido de un cambio

```mermaid
flowchart TD
    A[Idea del usuario] --> B[Especificación y tickets<br>issues de GitHub]
    B --> C[Implementación con tests<br>una rama y un PR]
    C --> D[Revisión<br>estándares y especificación]
    D -->|hay que corregir| C
    D -->|aprobado y CI en verde| E[Pruebas en el celular<br>por comando y a mano]
    E -->|algo falla| C
    E -->|todo bien| F[dev]
    F -->|iteración completa y OK del usuario| G[main: se publica la versión]
```

1. **Especificación.** Cada función empieza como un issue que dice el problema, la solución, las decisiones y cómo se prueba. Si es grande se divide en tickets, y cada ticket entrega algo que funciona de punta a punta.
2. **Implementación.** El implementador recibe el issue, las reglas del repo y una nota con lo que aprendieron los anteriores. Trabaja en su propia copia del repo (un *worktree*), así dos agentes no se pisan.
3. **Revisión.** Los dos revisores leen el PR por separado. El orquestador separa lo que se corrige antes de integrar de lo que se acepta como está, con el motivo, y lo deja escrito en el PR. Corrige quien escribió el código.
4. **Pruebas en el celular.** Lo que se puede comprobar por comando lo hace el probador, que al terminar deja el celular como estaba. El usuario prueba solo lo que hay que tocar o juzgar. Todo queda en [pruebas-manuales.md](pruebas-manuales.md).
5. **Integración.** El orquestador integra en `dev`. Cuando una iteración está completa y el usuario la aprobó, pasa a `main` y se publica sola.

Si el celular no está disponible, el cambio puede entrar a `dev` antes de probarse, pero sus issues quedan abiertos hasta que pase las pruebas.

## Dónde está el contexto

Un agente nuevo no recuerda nada de los anteriores, así que lo que tiene que saber está escrito:

| Archivo | Para qué |
|---|---|
| [CLAUDE.md](../CLAUDE.md) | Punto de entrada: qué leer y dónde |
| [CONTEXT.md](../CONTEXT.md) | El vocabulario del proyecto, igual en el código, los issues y las charlas |
| [SRS-launcher.md](SRS-launcher.md) | Los requisitos, numerados |
| [adr/](adr/) | Las decisiones técnicas y por qué se tomaron |
| [agents/](agents/) | Cómo se trabaja y cómo se escribe el código |

Fuera del repo hay dos cosas más: la nota de traspaso entre implementadores y la memoria del orquestador, con las preferencias del usuario.

## Límites

- Los implementadores no integran, no tocan el celular y no desactivan un control para que algo pase.
- Un error que se repite se convierte en una regla automática siempre que se pueda.
- Antes de cambiar un ajuste del celular se guarda su valor, y al final se restaura.
- Las claves de firma, los mensajes y cualquier otro dato privado no entran al repo, al log ni a la evidencia de las pruebas.
- Nada se publica sin el OK del usuario.

## Qué aprendimos

- **Revisar encuentra lo que los tests no.** La revisión de [#69](https://github.com/tomatorivera/syt-launcher/pull/69) descubrió que, con syt como inicio, una app bloqueada se abría al segundo intento. Los tests pasaban.
- **El celular encuentra lo que la revisión no.** El contador de desbloqueos tenía tests y revisión, y en el celular se quedaba en 0: Android no le entregaba ese aviso a la app ([#78](https://github.com/tomatorivera/syt-launcher/pull/78)).
- **Probar puede romper lo que se prueba.** Un comando habitual para leer la pantalla (`uiautomator dump`) desconecta los servicios de accesibilidad, justo lo que usa syt para bloquear. Por eso está prohibido.
- **La memoria de un agente cuesta.** Seguir con el mismo ahorra que vuelva a leer el proyecto, pero cada paso carga todo su historial. Lo retomamos mientras es corto; cuando crece demasiado, lo reemplaza uno nuevo con la nota de traspaso.
- **Más agentes no siempre es más rápido.** Dos implementadores es el límite que aguantan la PC y la atención del orquestador.
- **El diseño se mira antes de mostrarlo.** La primera propuesta visual se entregó sin haberla visto dibujada, y se descartó entera. Funcionó cuando el usuario dibujó las pantallas principales y el agente revisó cada imagen antes de enviarla.
- **"Terminó" no es "salió bien".** Un comando que espera los tests puede terminar sin error aunque hayan fallado. Se lee siempre el resultado, y de qué commit es.
