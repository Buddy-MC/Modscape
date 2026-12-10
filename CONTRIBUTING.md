# 贡献指南 · Contributing

Modscape（模组盛景）是一个加载时翻译层：在 FML 发现 mod 之前，把旧版本 Forge 模组翻译成 NeoForge 1.21.1 能执行的代码。
我们欢迎任何**通用**的修复、翻译词条和测试结果。

## 三条底线

1. **不针对单个 mod 写死。** 没有按 mod id、类名、jar 名的分支，没有专用 JEI 分类、配方转换或补丁 jar。
   接受度测试用的 mod 是**样本**，不是代码路径。
2. **修通用规则。** 一个模组暴露的是缺口：重映射表、API shim、数据转换、Mixin 修复、软链接、JEI 桥。
   修好一次，后面所有需要它的模组都能用。
3. **说清楚没测什么。** PR 和回复里如实写明哪些只在编译/离线检查里验证过，哪些没有进游戏。

范围：本 fork 只增强 **1.20.1** 管线；1.7.10 与 1.12.2 层来自上游，不在本仓库改动。

## 开发环境

- JDK 21（默认 JDK 26 会报 `Unsupported class file major version 70`）
- `./gradlew build`
- `./gradlew compileJava --rerun`，然后 `./gradlew generateShimIndex`（检查 phantom field access）
- `./gradlew checkLegacyMod -PlegacyJar=a.jar,b.jar`：离线链接检查（不启动游戏）
- `tools/dev/verify.sh`：具名回归套件
- `./gradlew runClient` / `tools/dev/run-subset.sh <片段>`：客户端/服务器实测

测试 mod 由用户自备，`test-mods*/`、`run*/mods` 都在 gitignore 里；**不要提交或分发 mod jar**。

## 提交 PR

1. 从 `main` 开分支（例如 `fix/mixin-shadow-1201`）。
2. 带上能复现问题的测试样本说明（mod 名、版本、日志片段）。
3. 跑 `./gradlew check`（包含 `check_mod_specific.py`；基线只允许下降）。
4. PR 描述写：改了什么通用规则、影响哪些模组族、**没有测试什么**。
5. 不要顺手改 1.7.10 / 1.12.2 层，也不要扩大 `mod-specific-baseline.txt`。

## 报“跑不了”的模组

请提 **Issue**，附上：

- mod 名称与版本，以及它依赖的库（Jar-in-Jar 也要写）
- `logs/latest.log`
- `logs/legacyconnector-report.txt`
- 复现步骤：启动失败 / 进世界失败 / 某个功能报错

先看报告里的未解析引用与降级项。**请勿将兼容性问题归责于模组作者**：缺少的是我们尚未收录的词条。

## 链接

- 仓库：<https://github.com/Buddy-MC/Modscape>
- 原理页：<https://github.com/Buddy-MC/Modscape/blob/main/docs/architecture-1.20.1.html>
- 开发文档：<https://github.com/Buddy-MC/Modscape/blob/main/docs/wiki/Development.md>
