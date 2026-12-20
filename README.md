# BuilderPro (Fabric 1.21.11, client-side)

Commands
- /builderpro ai <prompt>   build something in front of you
- /builderpro providers     show provider status / cooldowns
- /builderpro reload        reload config/builderpro.json
- /builderpro stop          clear the pending build queue

Setup
1. Copy gradlew, gradlew.bat and the gradle/ folder from one of your other Fabric projects (e.g. Block Radar) into this folder.
2. ./gradlew build  ->  build/libs/builderpro-1.0.0.jar
3. Launch once, then edit .minecraft/config/builderpro.json and add API keys.
4. You need permission to run /fill and /setblock (singleplayer with cheats, or op).
