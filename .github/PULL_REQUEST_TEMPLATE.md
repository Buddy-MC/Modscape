## 改了什么

<!-- 用几句话说明：修的是哪个缺口，为什么是通用规则。 -->

## 通用规则

- 修改的层（勾选并说明）：
  - [ ] 映射表（`mc-*.tsv` / `lib-*.tsv` / `forge-*.tsv`）
  - [ ] API shim / bridge / synthesize
  - [ ] 数据转换（worldgen / 配方 / 标签）
  - [ ] Mixin 修复 / 软链接
  - [ ] JEI / 其它桥
- 影响的模组族：
- 对应 issue：

## 测试

- [ ] `./gradlew check`
- [ ] `./gradlew compileJava --rerun` + `./gradlew generateShimIndex`
- [ ] `./gradlew checkLegacyMod -PlegacyJar=...`（离线链接检查）
- [ ] `tools/dev/verify.sh <suite>`
- [ ] 服务器自测（`runServerSubTest` / `run-subset.sh`）
- [ ] 客户端实测（`runClient`）
- [ ] 都没有跑（说明原因）

## 没有测试什么

<!-- 必填。例如：只在离线检查里验证过，没有进游戏；没有测某分支/维度。 -->

## 检查单

- [ ] 没有按 mod id、类名或 jar 名写分支（不搞特殊）
- [ ] 没有提交或分发 mod jar
- [ ] 没有修改 1.7.10 / 1.12.2 层
- [ ] 没有扩大 `tools/dev/mod-specific-baseline.txt`
- [ ] 文档/注释如实说明没测什么
