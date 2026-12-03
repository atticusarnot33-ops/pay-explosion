# Pay Explosion (Fabric, Minecraft 1.21.11)

Plays an on-screen + in-world explosion when chat says someone paid you.
Tiers: $1M, $10M, $100M, $1B, $10B, $100B.

## Build
1. Install JDK 21 (or 25) and set it as JAVA_HOME. Gradle 9.2.1 does not run on newer JDKs yet.
2. Get the Gradle wrapper (this zip has only its properties file):
   `gradle wrapper --gradle-version 9.2.1`  (or open the folder in IntelliJ IDEA and import)
3. `./gradlew build`
4. Jar: `build/libs/pay-explosion-1.0.0.jar` -> put in `.minecraft/mods/` with Fabric Loader + Fabric API.

## Test without real money
In-game: `/payexplosion 1` ... `/payexplosion 6`

## If real payments do not trigger it
Edit the `PAY` regex in PayExplosionClient.java to match the exact chat line DonutSMP shows.
