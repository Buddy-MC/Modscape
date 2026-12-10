<div align="center">

# 模组盛景 · Modscape

**让 1.20.1 的 Forge 模组，在 NeoForge 1.21.1 里继续运行。**

[![Release](https://img.shields.io/github/v/release/Buddy-MC/Modscape?label=release&color=5fd08a&labelColor=0b1110)](https://github.com/Buddy-MC/Modscape/releases)
[![License](https://img.shields.io/github/license/Buddy-MC/Modscape?color=5fd08a&labelColor=0b1110)](LICENSE)
[![Status](https://img.shields.io/badge/status-Alpha-d6a35c?labelColor=0b1110)](#支持范围)
[![Stage](https://img.shields.io/badge/stage-early-e07b5f?labelColor=0b1110)](#局限性与已知限制)
[![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1-5fd08a?labelColor=0b1110)](#支持范围)
[![NeoForge](https://img.shields.io/badge/NeoForge-21.1-5fd08a?labelColor=0b1110)](#支持范围)
[![Issues](https://img.shields.io/github/issues/Buddy-MC/Modscape?color=d6a35c&labelColor=0b1110)](https://github.com/Buddy-MC/Modscape/issues)

同时完整保留上游最成熟的两个版本线：**1.7.10** 与 **1.12.2**。
原始 jar 不改一个字节 · 启动时翻译 · 运行时适配

</div>

<p align="center">
  <img src="docs/brand-poster.png" alt="模组盛景：版本汇聚一方世界" width="100%">
</p>

> 下载：[Releases](https://github.com/Buddy-MC/Modscape/releases) ·
> 贡献：[CONTRIBUTING](https://github.com/Buddy-MC/Modscape/blob/main/CONTRIBUTING.md) ·
> 问题：[Issues](https://github.com/Buddy-MC/Modscape/issues) ·
> 原理：[docs/architecture-1.20.1.html](docs/architecture-1.20.1.html)

> Modscape（模组盛景）是 [Legacy Connector](https://github.com/kylepitcock/Legacy-Connector) 的瘦身分支。
> 主线是把 **1.20.1 → 1.21.1** 这条兼容管线做扎实；上游已经成熟的 **1.7.10** 与 **1.12.2** 支持完整保留。

> [!WARNING]
> **极早期项目（Alpha）**：整体结构还不稳定——包与路径、配置键、产物命名、内部 API 都可能调整。
> 只建议测试与尝鲜，**进世界前务必备份**；已知限制见 [局限性与已知限制](#局限性与已知限制)。

---

## 一句话

NeoForge 1.21.1 本身不认识 Forge 1.20.1 的模组。

Modscape 在游戏启动、FML 看到 mod 之前，把 1.20.1 的 jar **就地翻译成 1.21.1 的字节码和数据**，再用一小组适配器补齐真正变了的 API 语义。

```
 Forge 1.20.1 jar
        │
        │  loader：识别 → 重映射 → 数据转换 → 缓存
        ▼
 NeoForge 1.21.1 runtime
        │
        │  adapters：Data Components / 事件 / 能力 / 网络 / JEI
        ▼
      能玩的 mod
```

**兼容不是魔法，是逐层翻译。**

> **“像给字典翻译一样：词太多了，不可能一次翻译完，只能多测 mod，遇到 mod 需要的词就翻译。”**
> 补的是**通用规则**：同一个缺口修好一次，后面所有需要它的 mod 都能用；测试的 mod 只是暴露缺口的样本，规则从不针对某一个 mod。

---

## 它怎么工作

| 层 | 做什么 |
|---|---|
| `loader/` | FML 的 service 层。扫描 `mods/1.20.1/`，识别版本，改写字节码（SRG → Mojang、Forge → NeoForge），转换配方/标签/战利品表，缓存翻译结果 |
| `src/main/java/legacyconnector/v1_20_1/` | 1.20.1 Forge API 的兼容面（事件、注册、物品栈 NBT 等） |
| `src/main/java/org/kylepitcock/legacyconnector/v1_20_1/` | 行为适配器：`migrate/`、`bridge/`、客户端/网络/注册表 |
| `src/main/java/legacyconnector/v1_7_10/`、`v1_12_2/` | 上游旧版本 shim，原样保留 |
| `tools/`、`testmods/` | 开发、探针与回归测试 |

JEI 也是同一套思路：1.20.1 mod 自带的 **JEI 15 插件**被保留，由通用的 **JEI 15 → 19** 适配层接到 1.21.1 的 JEI 上。不给任何 mod 写专属分类。

---

## 支持范围

| 版本 | 状态 |
|---|---|
| **Forge 1.20.1 → NeoForge 1.21.1** | **本分支主线**；**Alpha**，最近发版均为 Alpha，按真实游玩标准验收 |
| **Forge 1.7.10** | 上游 **Beta**，完整保留；最成熟的旧版本线之一 |
| **Forge 1.12.2** | 上游 **Beta**，完整保留；最成熟的旧版本线之一 |
| Forge 1.6.4 | 上游 Beta，保留 |
| Forge 1.5.2 / 1.4.7 | 上游 Alpha，保留 |
| Beta 1.7.3 / 1.2.5 | 上游 Alpha，保留 |
| 1.8 – 1.11.2 | 不在范围（上游也不支持） |

本分支的代码改动只针对 1.20.1；1.7.10、1.12.2 及其他旧版本层保持上游原样，仍然可以正常使用。

实测样本（只作测试夹具，不写进代码逻辑）：

- Alex's Mobs 1.22.9 + Citadel 2.6.3（1.20.1）
- Goety 2.5.61.1 + Goety: Revelation 2.3.6 + EndingLibrary 2.2.3（1.20.1）
- Bakeries 1.3.6 + Immersive Bakery 1.0.1 + Maid's Bakeries 1.1.0（1.20.1）
- Kaleidoscope Sauce 0.2.1 + Fragrant Orchard 1.0.0-alpha（1.20.1）
- Kaleidoscope Cookery 1.7.0 + ChineseFood 1.2.1（1.21.1 原生前置）
- JEI 19.x（1.21.1）
- **ATM10**（500+ 原生模组）加装以上 1.20.1 模组

标准：**能加载、能进世界、能完整游玩；JEI 能识别旧模组配方；报告 0 unresolved，降级项逐条确认。**

## 联动关系

低版本依赖高版本、高版本查询低版本，都经过 1.21.1 宿主：

![已加载模组的联动关系](docs/linkage-mods.png)

---

## 快速开始

### 玩家

1. 安装 **NeoForge 21.1.x**（Minecraft 1.21.1，Java 21）。
2. 从 [Releases](https://github.com/Buddy-MC/Modscape/releases) 下载 `modscape-<version>-neoforge-<mc>.jar`，放进 `mods/`。近期发版均为 **Alpha**，先备份世界。
3. 把 1.20.1 的 Forge mod 及它依赖的库放进 `mods/1.20.1/`。1.7.10 / 1.12.2 的旧 mod 分别放 `mods/1.7.10/`、`mods/1.12.2/`。
4. 把 **1.21.1 的 JEI** 放进 `mods/`（不要放 1.20.1 的 JEI）。
5. 启动。首次启动会翻译每个旧 jar，之后走缓存。
6. 看 `logs/legacyconnector-report.txt`：每个 jar 的识别结果、未解析引用、合成 API 都在里面。

> 同一个 mod 不要同时放 1.20.1 版和 1.21.1 原生版——modId 相同，会冲突。

### 开发者

```bash
# 需要 JDK 21 + Gradle 8.8
./gradlew build
./gradlew runClient      # 测试 mod 放 run/mods；1.20.1 的放 run/mods/1.20.1/
./gradlew bundleJar      # 产物：build/dist/modscape-<version>-neoforge-<mc>.jar
```

国内网络如果卡在 Gradle 发行包，可先下载 Gradle 8.8 到本地，或把 `gradle/wrapper/gradle-wrapper.properties` 的 `distributionUrl` 换成本地镜像。

---

## 三条底线

> **不特判 · 不改 jar · 不假装成功。**

- **不特判**：不按 mod 名写分支，不硬编码类名，不给某个 mod 写专属 JEI 分类/配方转换/mixin。测试挂了，就修它暴露的通用机制。
- **不改 jar**：原始 jar 不落地修改；翻译结果只进缓存。
- **不假装成功**：能加载不等于行为正确。客户端没跑过、JEI 没点开过，就写“未测试”。

---

## 设计规则

1. **通用优先。** 实现/合成缺失的 Forge 47 API，让所有用它的 mod 一起受益。
2. **原生扩展点。** 旧内容通过 1.21.1 的注册表、数据包、capabilities、biome modifier 进入游戏，不另起一套世界。
3. **跑 mod 自己的代码。** 调用原始回调，不手工重写 mod 的行为。
4. **不拖垮宿主。** 旧生成器/渲染器/处理器抛异常时，限流记日志并跳过。
5. **真实行为，不是空壳。** 只能 no-op 的成员要说明原因。

完整规则见 `CLAUDE.md` 与 `AGENTS.md`。

---

## 仓库结构（瘦身版）

```
src/           运行时 mod、1.20.1 兼容层、旧版本 shim
loader/        FML service 层：识别、重映射、数据转换、缓存
tools/         探针、回归测试、客户端脚本
testmods/      测试夹具
docs/wiki/     上游开发文档（保留文本，剔除截图）
run/           本地测试实例（gitignored）
```

上游的 `docs/images`、`docs/screenshots`、兼容站数据与 `examples` 未包含在本仓库；本仓库只保留页面部署所需的最小 workflow。

---

## 参与贡献

- 先读 **[CONTRIBUTING.md](https://github.com/Buddy-MC/Modscape/blob/main/CONTRIBUTING.md)**：通用规则、测试命令、PR 检查单。
- 模组跑不了：用 **Issue 模板**提交，附 `logs/latest.log` 与 `logs/legacyconnector-report.txt`。
- 欢迎 PR：补通用词条、修映射、加测试样本；不按 mod 写死，不提交 mod jar。
- 请不要把兼容性问题归责于模组作者：缺少的是我们尚未收录的词条。

## 常见问题

**为什么不直接把 1.20.1 的 jar 丢进 `mods/`？**
因为它面向 Forge 47 / 1.20.1 编译，1.21.1 的 NeoForge 21.1 在包名、事件、Data Components、配方格式上都不同。必须在 FML 加载前翻译。

**JEI 为什么能认出 1.20.1 mod 的配方？**
mod 自带的 JEI 15 插件被保留，通用适配层把 JEI 15 的调用翻译到 JEI 19。不是给每个 mod 重写一套 JEI 页面。

**1.7.10 / 1.12.2 还能用吗？**
能。它们是上游的 Beta 线，完整保留；本分支不改动这两层，插件和 mod 仍按原方式工作。

**为什么“1.21.1 的原版本体 + 1.20.1 的附属 mod”不保证？**
因为附属 mod 是针对 1.20.1 版本体的 API 编译的。本体升到 1.21.1 时改了自己的方法签名（例如 ChineseFood 的 `extractItem(Player)` 变成了 `extractItem(Player, ItemStack)`）。这不是 Minecraft/Forge API 的变化，兼容层不负责翻译**另一个 mod 的 API**。这是下游 mod 的适配问题，不是兼容层该按 mod 名写死桥接去兜的。修法只有两个：下游 mod 自己适配新版本体，或本体和附属都用 1.20.1。

**能保证所有 1.20.1 mod 都能跑吗？**
不能。1.20.1 管线目前是 Alpha；深度 mixin 到 vanilla 内部、依赖旧渲染管线的 mod 可能“能加载但行为不对”。先备份世界。

**显示名和内部 ID 为什么不一样？**
显示名是 **模组盛景 / Modscape**；FML `mod_id` 是 `modscape`（mod 列表、依赖、产物文件名都用它），配置在 `config/modscape.properties`（旧的 `config/legacyconnector.properties` 仍会读取并迁移）。层内部的数据/注册表命名空间保持 `legacyconnector`，缓存目录仍是 `run-*/.legacyconnector/cache`，这样旧世界、数据包与 addon 不受影响。

---

## 局限性与已知限制

- **极早期、结构不稳定**：目录/路径、配置键、产物命名和内部 API 都可能变化；addon API 尽量保持 PATCH 兼容，但不构成 1.0 承诺。
- **1.20.1 线是 Alpha**：最近发版均为 Alpha；能加载不等于行为正确，进世界前先备份。
- **不是所有模组都能跑**：能跑多少取决于词条/映射的覆盖；没测过的新 1.20.1 模组大概率需要补词条。
- **深度 Mixin 与旧渲染**：目标方法改名或结构变化时，注入会降级或丢弃；可能出现“能加载但表现不对”。
- **只翻译 Minecraft / Forge，不翻译另一个 mod 的 API**：依赖下游模组自身方法签名变化的附属，仍需下游自己适配。
- **跨版本依赖有限**：1.20.1 附属依赖 1.21.1 原生前置可以（如 Sauce → Cookery）；依赖另一个旧模组 API 的附属仍受那个模组影响。
- **软链接是运行时兜底**：缺失符号先放占位符，只有真正执行到那一行才报错，不是提前保证。
- **数据转换可能丢功能**：复杂 worldgen、配方、进度以报告中的降级项为准。
- **JEI 桥是通用适配**：不保证每个旧插件的全部页面都完整。
- **首次启动慢、占空间**：翻译按 jar 缓存；改动 loader/shim 后需清缓存再测。
- **范围外**：1.8–1.11.2 不支持；Beta/Alpha 老 jar 时代不保证；本 fork 不维护 1.7.10 / 1.12.2 层的改动。

看到“未测试”就是真的没测；遇到问题请带 `latest.log` 与 `legacyconnector-report.txt` 提 Issue。

---

## 相关链接

- 仓库：[Buddy-MC/Modscape](https://github.com/Buddy-MC/Modscape)
- 下载：[Releases](https://github.com/Buddy-MC/Modscape/releases)
- 问题：[Issues](https://github.com/Buddy-MC/Modscape/issues) · [Issue 模板](https://github.com/Buddy-MC/Modscape/issues/new/choose)
- 贡献：[CONTRIBUTING.md](https://github.com/Buddy-MC/Modscape/blob/main/CONTRIBUTING.md)
- 原理：[docs/architecture-1.20.1.html](docs/architecture-1.20.1.html)
- Upstream: [kylepitcock/Legacy-Connector](https://github.com/kylepitcock/Legacy-Connector)
- Upstream wiki: [Legacy Connector Wiki](https://github.com/kylepitcock/Legacy-Connector/wiki)
- Source docs: [docs/wiki](docs/wiki/Home.md)
- Sinytra Connector (Fabric mods on NeoForge): [Sinytra/Connector](https://github.com/Sinytra/Connector)
- NeoForge: [neoforged.net](https://neoforged.net/) · [docs.neoforged.net](https://docs.neoforged.net/)
- JEI: [mezz/JustEnoughItems](https://github.com/mezz/JustEnoughItems)
- Upstream Modrinth page: [legacyconnector](https://modrinth.com/mod/legacyconnector)

---

## 许可与致谢

MIT，保留上游版权与许可声明。基于 [Legacy Connector](https://github.com/kylepitcock/Legacy-Connector)（作者 kylepitcock，上游 commit `2367f12`）与上游致谢列表；本仓库的 1.20.1 管线、`modscape` mod id、文档改动属于 Modscape 贡献者。详见 `LICENSE` 与 `THIRD_PARTY_NOTICES.md`。

**特别感谢 kylepitcock 与所有上游贡献者。** Modscape 是社区分支，不是 Legacy Connector 的官方发行版。
