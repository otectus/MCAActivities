# Compatibility Matrix (`0.1.0`)

## 1. Platform & Loader Targets

| Target | Loader / Toolchain | Java | Verified Tasks | Status |
| :--- | :--- | :---: | :--- | :--- |
| **Minecraft `1.20.1`** | Forge `47.4.23` (`[47,48)`), ForgeGradle 6, MixinGradle `0.7.38`, official mappings | Java 17 | `check`, `test` (74/74), `build`, `reobfJar`, `apiJar`, `verifyApiJar`, `checkJarContents`, `compileAddonExampleJava`, `runGameTestServer` (8/8), `check_mod.py` (0/0/0), live Forge 47.4.23 server QA (V1a/V1b/V1c + real MCA 7.7.5 & TTC 6.1.2) | **Supported & Verified** |
| **Minecraft `1.21.1`** | NeoForge `21.1.268`, ModDevGradle `2.0.149`, Mojmap (shared `common-core/`) | Java 21 | `test` verified after `common-core/` AI & rule upgrades | **Shared Core Verified** |

---

## 2. Table Top Craft (`table_top_craft`) Compatibility (Forge 1.20.1)

| Build | SHA-256 | Registered Variants Probed | Mixins Applied | Status |
| :--- | :--- | :--- | :---: | :--- |
| **Forge `1.20.1-6.1.2`** (CurseForge `467136:5318681`) | `f27c7028ba08932986b170c06abcf991c98af14746ac045e237781b58ac5d82c` | 43 Chessboards, 43 Connect Four boards, 1 Tic-Tac-Toe board, 43 Chess Clocks (1 decorative `ChessPieceFigureBlock` excluded) | `9/9` optional `@Pseudo` mixins verified on live Forge 47.4.23 dedicated server | **OPERATIONAL (Chess, Connect Four, Tic-Tac-Toe, Timer)** |

- **Zero Static Bytecode Linkage**: Verified by `NoMcaStaticLinkTest` (0 references to `andrews/table_top_craft`, `net/mca`, or `forge/net/conczin/mca` in compiled main bytecode).
- **Optional Loading**: Verified on live Forge 47.4.23 dedicated server with TTC absent (`NOT_INSTALLED`, exit 0), TTC installed + `enableTableTopCraftIntegration = false` (`DISABLED_BY_CONFIG`, exit 0), and full reference pairing (`ACTIVE`, exit 0).

---

## 3. Companion Mod Matrix (Forge 1.20.1 Live Coexistence Verified)

| Mod (`modId`) | Tested Version on Forge 47.4.23 | Mechanism | Live Server Boot Status |
| :--- | :--- | :--- | :--- |
| **MCA Reborn** (`mca`) | `7.7.5` (`minecraft-comes-alive-7.7.5-1.20.1-universal.jar`, + `architectury-9.2.14`) | Pure `MethodHandles` reflection (`McaBinding`) | **ACTIVE** (real villagers played all 3 TTC games) |
| **Table Top Craft** (`table_top_craft`) | `1.20.1-6.1.2` | Exact-descriptor reflection + 9 optional `@Pseudo` mixins | **ACTIVE** (`9/9` mixins, all 4 subsystems `OPERATIONAL`) |
| **MCA: Conversations** (`mcaconversations`) | `2.1.1` | Reflection (`ConversationsBridge`) | **ACTIVE** |
| **MCA: Quests** (`mcaquests`) | `2.0.4` | Quarantined `QuestsGate` | **ACTIVE** |
| **MCA: Reputation** (`mcareputation`) | `0.7.2` | Quarantined `ReputationGate` | **ACTIVE** |
| **MCA: Crime** (`mcacrime`) | `1.0.4` (+ `geckolib-4.8.6`) | Quarantined `CrimeGate` | **ACTIVE** |
| **MCA: Kingdoms** (`mcakingdoms`) | `0.6.1` | Quarantined `KingdomsGate` | **ACTIVE** |
| **Townstead** (`townstead`) | `0.8.2-1.20.1` | Quarantined `TownsteadGate` + `gathering.json` chronicle | **ACTIVE** |
| **MCA Mob Compat** (`mcamobcompat`) | `0.4.3-1.20.1` | Hostile proxy tag guard | **Coexists cleanly** |
| **Effective Instruments** (`effectiveinstruments`) | `1.7.1` | Reflective probe | **ACTIVE** |
| **Standalone (Zero Companion APIs)** | `runGameTestServer` (8/8) | Quarantined gates, runtime classpath excluded | **Verified Passing** |
