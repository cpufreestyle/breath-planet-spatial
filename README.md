# 清空 · MR — Android Spatial 工程

PICO Space Program 2026 参赛作品的 **PICO Spatial（Kotlin + Jetpack Compose）工程根目录**。
本目录同时是镜像仓库 [cpufreestyle/breath-planet-spatial](https://github.com/cpufreestyle/breath-planet-spatial) 的根，
因为 PICO Vibe Lab 云端打包要求「一个仓库只放一个应用，工程根目录就是仓库根目录」。

**日常开发请在主仓库改**：[cpufreestyle/breath-planet](https://github.com/cpufreestyle/breath-planet) 的 `app/` 目录，
本镜像由主仓库 `git subtree split --prefix=app` 生成，不要直接在镜像仓库提交。

## 作品

《清空 · MR》：一个关于「替人整理遗物」的 MR 空间应用。站在自己家的客厅里，面前浮着逝者住了四十七年的房间，
把 32 件遗物分进四只箱子——留下、捐赠、回收、丢弃。墙是半透明的，你的真实房间就在旧屋的墙后透出来；
每装完一件屋子暗一分，32 件放完灯全灭。

空间化升级内容：三态容器（planar HUD / 体积窗 / Stage）、壳体材质透光改造（44 个壳体节点）、
PlaneAnchor 地面锚定（房间落到玩家真实地板）、GLB 减面 88.2%、左右手手柄与捏合射线兜底、空间音频。

## 构建

要求 JDK 17、Gradle wrapper 8.13（仓库已带）、AGP 8.13.2、`compileSdk/targetSdk = 35`、`minSdk = 35`、`arm64-v8a`。

```bash
export JAVA_HOME=/path/to/jdk-17      # JDK 27 会被 AGP 拒绝
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleRelease   # 产出 app/build/outputs/apk/release/app-release-unsigned.apk
./gradlew assembleDebug     # 调试包
./gradlew test              # JVM 单元测试（54 项）
```

APK 由 PICO Vibe Lab 创作者平台统一签名，本工程不配置 release 签名。

## 同步方式（主仓库 → 本镜像）

```bash
git subtree split --prefix=app -b split-app
git push -f <本镜像仓库> split-app:main
```

随后在 Vibe Lab 的「重新提交」里把 Commit ID 换成新的 40 位 sha。

## License

MIT（见 `LICENSE`）
