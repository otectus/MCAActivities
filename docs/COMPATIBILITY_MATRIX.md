# Compatibility Matrix (`0.1.0`)

## 1. Platform & Loader Targets

| Target | Loader / Toolchain | Java | Verified Tasks | Status |
| :--- | :--- | :---: | :--- | :--- |
| **Minecraft `1.20.1`** | Forge `47.4.23` (`[47,48)`), ForgeGradle 6, official mappings | Java 17 | `check`, `test` (35/35), `build`, `apiJar`, `verifyApiJar`, `checkJarContents`, `compileAddonExampleJava`, `runGameTestServer` (5/5), `check_mod.py` | **Supported & Verified** |
| **Minecraft `1.21.1`** | NeoForge `21.1.268` (`[4,)` loader), ModDevGradle `2.0.149`, Mojmap | Java 21 | `check`, `test` (33/33), `build`, `apiJar`, `verifyApiJar`, `checkJarContents`, `compileAddonExampleJava`, `runGameTestServer` (5/5), `check_mod.py` | **Supported & Verified** |

---

## 2. MCA Reborn Reflective Probe Compatibility (`McaBindingProbeTest`)

| Loader | Probed Versions (`mca_probe_versions`) | Binding Status | Missing Required Members |
| :--- | :--- | :---: | :---: |
| **Forge `1.20.1`** | `7.6.20+1.20.1`, `7.6.26+1.20.1`, `7.7.0-beta.2+1.20.1`, `7.7.1-alpha.2+1.20.1`, `7.7.1-beta.1+1.20.1`, `7.7.1-beta.2+1.20.1`, `7.7.1-beta.6+1.20.1`, `7.7.2+1.20.1` (8 jars) | `BOUND` | `0` across all 8 jars |
| **NeoForge `1.21.1`** | `EGdYukBI`, `ZvtiqhuE` (2 POM-backed cached Modrinth jars; raw cache jars `S2Ln2tIn`/`YKhJZ85x` inspected by class/bytecode scan only) | `BOUND` | `0` across both probed jars |

---

## 3. Optional Companion Mod Matrix

| Mod (`modId`) | Forge 1.20.1 Status | NeoForge 1.21.1 Status | Compile-Time Artifact / Mechanism |
| :--- | :--- | :--- | :--- |
| **MCA Reborn** (`mca`) | Dynamic Runtime (`mandatory=false` in `mods.toml`) | Optional Runtime (`type="optional"` in `neoforge.mods.toml`) | Pure `MethodHandles` reflection (`NoMcaStaticLinkTest` verified) |
| **Table Top Craft** (`table_top_craft`) | Supported (`6.1.2` / `TSPHNuY1`) | **Unavailable upstream** (`UNAVAILABLE_API`, native boards active) | Reflective `TableTopCraftBinding` + `TableTopCraftBoardBridge` |
| **MCA: Conversations** (`mcaconversations`) | Reflective Integration | Reflective Integration | Reflection (`ConversationsBridge`; no upstream `-api.jar`) |
| **MCA: Quests** (`mcaquests`) | Supported (`mcaquests-2.0.0-api.jar`) | Partial (`mcaquests-1.9.3-api.jar` — `McaQuestsApi.notifyVillagerConversation` only; `NarrativeApi` absent) | Quarantined `QuestsGate` behind `ModList` |
| **MCA: Reputation** (`mcareputation`) | Supported (`mcareputation-0.6.6-api.jar`) | Supported (`mcareputation-0.6.6-api.jar`) | Quarantined `ReputationGate` behind `ModList` |
| **MCA: Crime** (`mcacrime`) | Supported (`mcacrime-0.9.7-api.jar`) | Supported (`mcacrime-0.9.7-api.jar`) | Quarantined `CrimeGate` behind `ModList` |
| **MCA: Kingdoms** (`mcakingdoms`) | Supported (`mcakingdoms-0.5.0-api.jar`) | Supported (`mcakingdoms-0.4.2-api.jar`) | Quarantined `KingdomsGate` behind `ModList` |
| **Townstead** (`townstead`) | Supported (`townstead-api-0.8.0+1.20.1-v1.jar`, `<0.9`) | Supported (`townstead-api-0.8.0+1.21.1-v1.jar`, `<0.9`) | Quarantined `TownsteadGate` behind `ModList` |
| **Effective Instruments** (`effectiveinstruments`) | Reflective Probe | Reflective Probe | Method reflection (`RunecraftBridges`) |
| **Runic Skills / Races / Gods & Immersive Smithing** | Reflective Probe + `FutureContracts` | Reflective Probe + `FutureContracts` | Reflection + public API SPI (`RunecraftBridges`) |
| **Runecraft Core** (`runecraftcore`) | `UNAVAILABLE_API` | `UNAVAILABLE_API` | Exposes no public Java API; customize via config/datapacks |
| **Standalone (Zero Companion APIs on Classpath)** | Verified passing via `gameTest` runtime classpath exclusion | Verified passing via `gameTest` runtime classpath exclusion | Graceful degradation, zero `NoClassDefFoundError` |
