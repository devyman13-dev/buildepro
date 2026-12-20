# BuilderPro (Fabric 1.21.11, client-side)

Commands
- /builderpro ai <prompt>   build something in front of you
- /builderpro key <provider> <key>   save an API key (e.g. /builderpro key groq gsk_...)
- /builderpro providers     show provider status / cooldowns
- /builderpro reload        reload config/builderpro.json
- /builderpro stop          clear the pending build queue

Setup
1. Copy gradlew, gradlew.bat and the gradle/ folder from one of your other Fabric projects (e.g. Block Radar) into this folder.
2. ./gradlew build  ->  build/libs/builderpro-1.0.0.jar
3. Launch once, then edit .minecraft/config/builderpro.json and add API keys.
4. You need permission to run /fill and /setblock (singleplayer with cheats, or op).

CI / releases (GitHub Actions)
- Every push and pull request builds the jar; download it from the run's "Artifacts".
- To publish a release: git tag v1.0.0 && git push origin v1.0.0  -> the jar is attached to a GitHub Release automatically.
- Add your API keys locally only; never commit config/builderpro.json.

Mod Menu
- With Mod Menu installed, open Mods -> BuilderPro -> config button to paste your API keys (masked) and toggle providers.
