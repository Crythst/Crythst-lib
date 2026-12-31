# Crythst

**Crythst** 是一个独立的、MIT 许可的 **模块化 Fabric 核心库**，面向 **Minecraft / Fabric 26.4.1**。

它提供可组合的基础子系统：配置、可选模块生命周期、权限、玩家事件、世界区域存储/编辑、世界生成、蓝图/schematic 读取与粘贴、通用渲染生命周期 API，以及通用客户端渲染与纹理工具。

物理模拟、体素结构、传送门、装配及其渲染和同步实现在独立的 **[Crythst-quasar](https://github.com/Crythst/Crythst-quasar)** 项目中；区域 tick、subtick、自动步进、tick 计时工具和客户端区域/Subtick 展示拆在独立的 **TickUtils** 项目中。Quasar 与 TickUtils 都依赖本核心库。

- 模组 ID：`crythst`
- Java 包名：`io.mikaple.crythst`
- 当前版本：`0.1.0`
- 运行环境：Java 25、Fabric Loader 0.20.1+、Fabric API 0.169.5+26.4.1
- 平台：Windows / macOS / Linux（x86_64、arm64）+ Android（FCL、PojavLauncher 等）

> 完整文档在 **[Crythst-docs](https://crythst.github.io/Crythst-docs/)**（[源码仓库](https://github.com/Crythst/Crythst-docs)）。

## 两个库的分工

| 项目 | 内容 |
| --- | --- |
| **Crythst**（本仓库） | 配置、模块生命周期、权限、玩家事件、世界区域存储/编辑、世界生成、蓝图/schematic 读取与粘贴、通用渲染 API、通用特殊渲染与纹理工具 |
| **TickUtils**（`../tickutils`） | 区域 tick 控制、subtick/autostep、计划刻排序与步进、`FixedStepClock`/`PoseTimeline` 等 tick 计时工具、区域 tick 同步与客户端展示 |
| **[Crythst-quasar](https://github.com/Crythst/Crythst-quasar)** | Bullet 物理后端、体素结构、世界碰撞、任意方向重力与玩家 OBB、实体交互、结构渲染、传送门、装配、持久化、多人同步，以及 schematic 到物理结构的实例化桥接 |

只使用核心能力的模组只依赖 `crythst`，不会引入 Bullet 原生库、物理结构或 tick/subtick 引擎实现。

## 核心模块

| 模块 | 职责 | 主要入口 |
| --- | --- | --- |
| `config` / `api.config` | JSON 配置读写与损坏恢复 | `CrythstConfig`, `ConfigFile`, `JsonConfigs` |
| `api.module` | 可选模块注册与生命周期 | `CrythstModule`, `CrythstModules` |
| `api.perm` / `integration.minecraft.perm` | 权限节点、存储与命令 | `PermissionModel`, `PermModule`, `PermCommand` |
| `api.playerevent` / `integration.minecraft.playerevent` | 服务端玩家事件总线 | `PlayerEventBus`, `PlayerEvents`, `PlayerEventModule` |
| `api.world` / `integration.minecraft.world` | 世界区域存储、编辑与运行时 | `WorldRegion`, `WorldRuntime`, `WorldModule` |
| `api.blueprint` / `api.schematic` / `integration.minecraft.blueprint` | Sponge/MCEdit/Litematica/Axiom/vanilla 蓝图与 schematic 读取、粘贴和命令 | `BlueprintReader`, `Blueprint`, `BlueprintPaster`, `BlueprintCommand`, `Schematic` |
| `api.worldgen` / `integration.minecraft.worldgen` | 世界生成注册与简单生成器 | `WorldGenRegistry`, `SimpleWorldGenerator`, `WorldGenModule` |
| `api.render` / `client.render` | 通用渲染生命周期、帧 pass、pipeline API；物品/星空/方块特殊渲染 | `CrythstRenderEvents`, `RenderApiClient`, `RenderPipelines` |
| `client.textures` | 灰度着色、外轮廓和运行时实体纹理 | `GrayscaleColorizer`, `RuntimeTextureCache` |
| `math` / `util` | 几何、包围盒与通用工具 | `Aabb`, `OrientedBox`, `Validate` |
| `integration.fabric` | 核心 Fabric 入口与网络 | `CrythstFabric`, `CrythstClient` |

## 快速开始

要求 **JDK 25**。

```bash
# 构建（编译 + 测试 + jar）
./glasew build

# 只运行测试
./glasew test

# 启动开发客户端/服务端
./glasew runClient
./glasew runServer

# 构建开发 jar
./glasew devJar
```

项目内自带 `glasew` 二进制（`gradle/glasew/glasew`），无需额外安装。`./gradlew` 与 `./glasew` 等价；原 Gradle wrapper 备份为 `gradlew.gradle-backup`。

构建产物：

- `build/libs/crythst-26.4.1-0.1.0.jar`：核心库发布 jar，不包含物理/Bullet 原生库；
- `build/libs/crythst-26.4.1-0.1.0-dev.jar`：开发 jar，额外包含 `crythst/dev-modules.txt`；
- `build/libs/crythst-26.4.1-0.1.0-sources.jar`：源码 jar。

## 依赖与构建顺序

```bash
cd Crythst && ./glasew jar
cd ../tickutils && ./glasew jar
cd ../Crythst-quasar && ./glasew jar
```

`TickUtils` 与 `Crythst-quasar` 默认读取相邻目录的 `../Crythst/build/libs/crythst-26.4.1-0.1.0.jar`（可用 `-Pcrythst_jar=` 覆盖）；`Crythst-quasar` 和 `Crythst-creative` 还默认读取 `../tickutils/build/libs/tickutils-26.4.1-0.1.0.jar`（可用 `-Ptickutils_jar=` 覆盖）。

## 相关文档

- [architecture.md](https://github.com/Crythst/Crythst-docs/blob/main/09-advanced/architecture.md)
- [api.md](https://github.com/Crythst/Crythst-docs/blob/main/09-advanced/api.md)
- [API_GAP_ANALYSIS.md](API_GAP_ANALYSIS.md)

## 许可

Crythst 以 **MIT License** 发布，版权归 mikaple 所有；完整文本见 [LICENSE](LICENSE)。

第三方组件与构建依赖的说明见 [NOTICE](NOTICE) 和 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
