# UHCAlcantarillas

UHC por equipos para Paper 1.21.11 · Java 21 · Gradle

## Compilar en GitHub
1. Sube **el contenido de este ZIP a la raíz** del repositorio (`build.gradle.kts`, `src/`, `.github/`…).
2. Cada `push` lanza el workflow **Build plugin** (pestaña *Actions*).
3. Descarga el jar en *Artifacts → UHCAlcantarillas* y cópialo a `plugins/`.
4. Para una release: crea un tag `v0.4.2` y el jar se adjunta solo.

En local: `gradle build` (el jar queda en `build/libs/`). La versión se cambia solo en `build.gradle.kts`.

## Comandos
| Comando | Qué hace |
|---|---|
| `/start` | Forma equipos, reparte el kit, teletransporta y empieza |
| `/uhcstop` | Resetea la partida y deja el servidor listo para otra |
| `/uhcrestart` (`/reiniciar`) | Reinicio completo para pruebas: vuelve al lobby y vacía inventario, cofre de ender y XP |
| `/ajustes` | Menú de ajustes (solo en el lobby) |
| `/coords` · `/tc <msg>` | Coordenadas / chat de equipo |
| `/dia <1-5>` | Cambia el día (PvP, anuncios, mobs) |
| `/pvp <on\|off>` | PvP a mano |
| `/templo <set\|remove\|tp\|list> [1-5] [x y z]` | Registro de los 5 templos |
| `/borde <tamaño\|stop\|info>` | Cierra el borde calculando el tiempo a velocidad de andar |
| `/final <iniciar\|jefe\|cancelar\|estado>` | Secuencia final |
| `/uhcgive <item> [cantidad]` | Items custom para pruebas |

Permisos: `uhc.admin` (op) y `uhc.bypass` (queda fuera de la partida).

## Items custom
Cabeza dorada, manzana de pepitas, pan dorado, carne podrida dorada y revividor (con recetas).
Los items comestibles se pueden usar aunque la barra de hambre esté llena.

## Estado del proyecto
Hecho: equipos, spawn aleatorio, borde, días con PvP, templos, final (con jefe simulado), items custom,
reglas (sin maza/lanza, Nether cerrado, escudos nerfeados), marcador y brújula de compañeros.

Pendiente: jefe real del final, mobs custom por día, gemas y alcantarillas.

## Cambios en 0.4.2
- Sin regeneración natural: se cancela por evento durante toda la partida y además se desactiva la regla de juego (nombres 1.21.11 y anterior). Se restaura al resetear.
- Cabeza dorada, manzana de pepitas, pan dorado y carne podrida dorada: ahora solo curan 2 corazones al instante (`items.heal: 4.0` en config).
- Nuevo `/uhcrestart` (alias `/reiniciar`) para reiniciar la partida entera sin tocar archivos.

## Cambios en 0.4.1
- Los spawns pendientes de jugadores desconectados al hacer `/start` ahora se guardan en `state.yml` (sobreviven a un reinicio).
- Escudo: ahora deja pasar el 10 % del daño (`shield.leak-percent: 10`). Si esa filtración mata, se acredita la kill al atacante.
- Cabeza dorada y revividor: ya no se gastan al hacer clic en un cofre, puerta, etc. (agachado fuerza el uso del item).
- Tamaño de equipo hasta 5 (el menú alterna 2 / 3 / 5).

## Cambios en 0.4.0
- Estructura del repo: ahora el build está en la raíz y compila el código actual (antes el workflow compilaba
  una copia antigua 0.1.0 de la subcarpeta `UHCAlcantarillas/`).
- `SpawnFinder`: ya no puede dejar la partida bloqueada en "STARTING"; evita cactus, magma, fuego, troncos, etc.;
  respeta el borde; usa un punto de reserva si no encuentra sitio seguro.
- `/start`: si el arranque tarda más de 120 s se cancela solo, y los callbacks antiguos se ignoran.
- Comida custom: `canAlwaysEat` para poder curarse con el hambre llena.
- `plugin.yml` toma la versión de Gradle. Comentarios de `config.yml` corregidos.
