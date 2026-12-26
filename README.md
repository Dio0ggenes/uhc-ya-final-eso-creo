# UHCAlcantarillas

UHC por equipos para Paper 1.21.11 · Java 21 · Gradle

## Compilar en GitHub
1. Sube **el contenido de este ZIP a la raíz** del repositorio (`build.gradle.kts`, `src/`, `.github/`…).
2. Cada `push` lanza el workflow **Build plugin** (pestaña *Actions*).
3. Descarga el jar en *Artifacts → UHCAlcantarillas* y cópialo a `plugins/`.
4. Para una release: crea un tag `v0.15.1` y el jar se adjunta solo.

En local: `gradle build` (el jar queda en `build/libs/`). La versión se cambia solo en `build.gradle.kts`.

## Comandos
| Comando | Qué hace |
|---|---|
| `/start` | Forma equipos, reparte el kit, teletransporta y empieza |
| `/uhcstop` | Resetea la partida y deja el servidor listo para otra |
| `/uhcrestart` (`/reiniciar`) | Reinicio completo para pruebas: vuelve al lobby y vacía inventario, cofre de ender y XP |
| `/ajustes` | Menú de ajustes (solo en el lobby) |
| `/coords` · `/tc <msg>` | Coordenadas / chat de equipo |
| `/dia <0-5>` · `/dia stop` · `/dia play [n]` | Cambia el día (PvP, anuncios, mobs) |
| `/pvp <on\|off>` | PvP a mano |
| `/templo <set\|remove\|tp\|list> [1-5] [x y z]` | Registro de los 5 templos |
| `/borde <tamaño\|play\|stop\|info>` | Controla la barrera |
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

## Cambios en 0.15.1
- Arreglado: `/start`, `/uhcstop` y `/uhcrestart` fallaban por la regla `naturalRegeneration`, que ya no existe en 1.21.11.

## Cambios en 0.15.0 (sin compilar ni probar)
- Arreglado: en 0.14.0 los mobs perdieron modelos y bloques en la cabeza.
- Espada: receta sin forma (2 lingotes + gema, o las 5 gemas) y el vuelo ya despega.
- Roja: 6 corazones a jugadores, 15 a mobs. Amarilla: destello, 20 s de invisibilidad total.
- Azul: ya no te ataca. Naranja: anillo visible, quema a rivales y el x1,5 cuenta si tú estás dentro.

## Cambios en 0.14.0 (sin compilar ni probar)
- El resource pack es opcional: sin él los objetos se ven vanilla. Usar con el pack v2.
- Modelos 3D de mobs solo si todos tienen el pack (`url` + `force`, o `everyone-has-it: true`).

## Cambios en 0.13.0 (sin compilar ni probar)
- Marcador "Weekly UHC": gemas restantes, kills, oro gastado, tiempo del server, tiempo jugado y grupo.
- 5 gemas con poderes (`/uhcgive gema_roja|amarilla|verde|azul|naranja`), lingotes y espada (`/uhcgive espada_gemas`).

## Cambios en 0.12.0 (sin probar en juego)
- `/dia stop` pausa (barrera, daño de barrera, PvP y reloj) y `/dia play [n]` continúa.
- `/ajustes` nuevo, por categorías.
- Muertos: modo espectador propio (vuelo, invisible, sin interacción) con cabezas de los equipos en la barra.

## Cambios en 0.11.0 (sin probar en juego)
- Barrera propia, cuadrada y atravesable (cristal rojo sin colisión), en lugar del borde vanilla.
- `/start` deja la partida en el **día 0** (PvP off, barrera quieta en 20.000). `/dia 1` la pone en marcha.
- Cada `/dia` la cierra durante 60 min: 16.000, 12.000, 8.000, 4.000 y 2.000 bloques de lado.
- Fuera: 1 corazón tras 30, 30, 10, 10, 5, 5, 3, 3, 2, 2 s y después cada segundo.
- Quien se conecta y ha quedado fuera tiene 120 s sin daño (tampoco puede atacar) y se le lleva dentro.
- `/borde play|stop|info|<tamaño>`; ajustes nuevos en `/ajustes`.

## Cambios en 0.10.1
- Zombi alto sin modelo propio: ahora es un husk alto (3 bloques) con armadura de cuero y trims "dune". Se puede volver al modelo con `mob-models.tall_zombie: true`.

## Cambios en 0.10.0 (menos modelos, más mobs normales)
- Solo conservan modelo propio: zombi alto, creeper de jungla, megacreeper y blaze wither (sin setas). Se controla con `mob-models:` en config.yml.
- El resto son mobs normales: bloque en la cabeza (phantom, loro con TNT, jaguar, vindicador, creaking, rana, hoglin y zoglin) o armadura con trims (esqueleto momificado y piglins del jinete).
- Loro: ahora va MÁS LENTO cuanto más cerca está de ti (`speed-far` / `speed-near`).
- Creepers de jungla y mega: siempre persiguen al jugador más cercano.

## Cambios en 0.9.0 (animaciones)
- Ciclo de caminar de 8 frames, animación de ataque, aleteo, respiración al estar quieto y balanceo al volar.
- Modelos rediseñados con rasgos propios: momia alta con vendas, esqueleto con aljaba, vindicador con seta gigante, creeper con flor, loro con bomba atada, piglin con corona, etc.
- Nueva opción `resource-pack.mob-yaw-offset` para girar los modelos si salen de espaldas.

## Cambios en 0.8.2
- Los modelos de los mobs ya miran hacia delante (se giraban 180 grados).

## Cambios en 0.8.1 (hongos y variantes)
- Todos los mobs custom llevan hongos por todo el cuerpo (3D) y hay 3 variantes de hongos (rojos, marrones y luminosos), una fija por cada mob.
- Items dorados rehechos para que se reconozcan mejor: manzana de pepitas, carne podrida dorada (con su hueso) y revividor (corazón dorado).

## Cambios en 0.8.0 (modelos propios para todos los mobs)
- **Modelos 3D propios** para los 12 mobs custom (y las 4 formas del jinete): el mob real se vuelve invisible y un modelo del resource pack lo sigue y se anima (caminar / aletear). Se desactiva con `resource-pack.use-mob-models: false`.
- Arreglado: los objetos nuevos (flechas, pluma, piel, resina, vara, mega poción, escamas, espada) no usaban sus texturas por un fallo de nombres.
- Items antiguos rehechos con estilo vanilla pero de oro (pan, carne, cabeza, manzana).
- `/uhcmob portal` ahora avisa de las coordenadas, comprueba que el portal se mantiene y vuelve a colocarlo si algo lo borra.

## Cambios en 0.7.0 (arreglos de mobs, loot y resource pack)
- Los mobs ya funcionan **sin necesidad de /start** (probados con /uhcmob; ponte en supervivencia o aventura, en creativo no te atacan).
- Jaguar: sin la IA de ocelote, te persigue, salta y se te sube encima. Rana: se acerca a saltos. Loro y phantom: vuelo propio hacia ti.
- El loro y el phantom, al subirte, explotan y dejan una nube de veneno. Creaking: la segunda fase ahora se mueve y ataca aunque lo mires.
- Portales del Nether a 10-18 bloques y exactamente a tu altura. Blaze y megacreeper hacen más daño; el megacreeper envenena al explotar.
- Drops nuevos: carne de zombie x16 (zombie alto), pólvora + pluma explosiva (loro), piel de rana, resina de jungla (creaking), vara de wither (blaze), mega poción (megacreeper) y escamas de phantom.
- Recetas: flecha dirigida, flecha de parálisis, flechas de mega veneno, espada de resina y pechera amortiguada. La resina en la mano quita 2 corazones de vida máxima.
- Resource pack (`UHCAlcantarillas-ResourcePack.zip`) con modelos de todos los items y texturas del zombie alto y del esqueleto momificado. Configurable en `resource-pack:`.

## Cambios en 0.6.0 (mobs completos)
- Día 3: **vindicador de hongos** (dos hachas, muy rápido, ataca el doble de rápido, veneno) y **phantom de jungla** (solo de noche, te agarra, te sube y te suelta).
- Día 4: **megacreeper** (eléctrico, grande, 100 % bloqueable con escudo, nube de veneno II) y **loro explosivo** (cada vez más rápido, te agarra y explota).
- Día 5: **portales del Nether** cerca de los jugadores (no se pueden usar) de los que salen esqueletos, piglins, el **esqueleto wither fusionado con blaze** (vuela, calaveras wither) y el **jinete del Nether** (piglin sobre hoglin que se zombifican y se enfadan al morir su compañero).
- Extras de spawn natural: **jaguar de hongos** (te inmoviliza ~3 s), **creaking de jungla** (40 corazones, quieto si lo miras, se quema al sol) y **rana dardo** (se sube encima con veneno y luego provoca alucinaciones de creepers falsos).
- `/uhcmob` ahora también acepta `portal` y `alucinacion` para probar.

## Cambios en 0.5.0 (mobs, parte 1)
- Sistema de mobs custom: reemplazan spawns naturales según el día (`mobs:` en config.yml, con `min-day` y `chance`).
- Día 1: **zombie alto** (husk de ~3 bloques, muy rápido, lanza flechas de veneno).
- Día 2: **creeper de jungla** (pequeño, rápido, explota sin romper bloques y deja nube de veneno y debilidad) y **esqueleto momificado** (bogged; tras 2 disparos pierde el arco y ataca cuerpo a cuerpo con veneno).
- `/uhcmob <mob|clear> [cantidad]` para probarlos. `/uhcstop` y `/uhcrestart` los eliminan.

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
