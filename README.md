# Enchanted Forest

![Enchanted Forest](enchanted-forest.png)

A small game built with **Pixscape Runtime** and **LibGDX**. Explore an enchanted forest as a mage, cast spells against monsters and spiders, and collect their gold.

The project demonstrates animations, particles, camera tracking, spatial depth sorting and a HUD for health and points.

Start with [the scene guide](SCENES.md) to follow one frame, see what survives a return trip and add another destination.

## Android touch controls

| Gesture | Action |
| --- | --- |
| Swipe and hold | Move in one of eight directions. Steer around the starting point and lift your finger to stop. |
| Tap | Cast lightning in the direction the mage is facing horizontally. |
| Double tap near the same spot | Cast an incantation that immobilizes enemies for 5 seconds. |

A single tap waits 250 ms for a possible second tap. A double tap casts only the incantation.

## Keyboard controls

| Key | Action |
| --- | --- |
| Arrow keys | Move the mage |
| B | Strike nearby enemies with the staff once per press, facing left or right |
| Space | Cast lightning |
| Enter | Cast the spinning spell for up to 5 seconds; use the arrow keys to move |
| Backspace | Cast an incantation that immobilizes enemies for 5 seconds |

Walk near a pile of gold to collect it. Each defeated enemy leaves 20 coins, worth 1 point each when they reach the score counter.

## Animation and movement speed

Edit [AnimationSpeed.java](core/src/main/java/games/pixscape/enchantedforest/AnimationSpeed.java) and rebuild.
Use `MAGE = scaled(2f)` to double the mage's speed or `MONSTERS = scaled(0.5f)` to halve the speed of monsters and spiders.
`FLYING_CREATURES` controls flight and wing beats. `GLOBAL` multiplies all three settings.

Each positive multiplier scales movement and clip playback together, including turns, attacks and hit reactions.
Spawn intervals, projectile flight and the five-second rotation and incantation durations stay in real game time.

## Project

The game runs on **Desktop**, **Android** and **HTML**.

The Pixscape Studio project is in the [studio](studio/) directory. Use **Pixscape Studio Free** to edit the scene, then export it to [assets/pixscape-project](assets/pixscape-project/).

## Links

- [Pixscape website](https://pixscape.games/)
- [Pixscape Studio releases](https://github.com/pixscapegames/pixscape-studio-releases)
- [Pixscape Runtime](https://github.com/pixscapegames/pixscape-runtime)
