<p align="center">
  <strong style="font-size:28px">Next Players · nps</strong><br>
  把 OpenList 网盘，变成你手机里的私人影院
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Compose">
  <img src="https://img.shields.io/badge/Media3-1.11-34A853?style=for-the-badge&logo=android&logoColor=white" alt="Media3">
  <img src="https://img.shields.io/badge/OpenList-云盘浏览-FF6B35?style=for-the-badge" alt="OpenList">
</p>

---

**Next Players（nps）** 是一个 Android 原生视频播放器，基于开源项目 [Next Player](https://github.com/anilbeesetti/nextplayer) 深度定制：本地播放保持原版体验，叠加 OpenList 网关的云端媒体库——网盘里的视频像本地一样浏览、续播、搜索、下载，全程不依赖任何第三方网盘客户端。

适合**自己网盘、自己看**：不提供内容源，只做你自己网盘的播放器。

## 功能

### 云端媒体库
- 接入 OpenList 网关，多账号管理，凭据 Android Keystore 加密存储
- 增量扫描：按目录 mtime 检查点跳过未变化目录，重扫不清空、不重复
- 远程缩略图自动刷新，token 过期自动重登重试
- 云端视频与本地视频统一瀑布流展示，顶栏开关可切「仅云端」
- 云端搜索、重命名、删除，长按与本地同等操作
- 继续观看、下载管理、断点恢复

### 播放器
- Media3/ExoPlayer 内核，手势亮度音量进度、倍速、字幕、音轨
- 后台播放、画中画、睡眠定时

### 插件系统（v1）
- 由网站打包的插件 zip（manifest.json + endpoints.json）导入即用
- 声明式 JSON 描述接口，JSONPath 字段映射，无需写代码
- 接口规范见 [docs/plugin-spec.md](docs/plugin-spec.md)

## 快速开始

**准备**：Android 8.0+（minSdk 24）、JDK 17、Android SDK（compileSdk 37）

```bash
git clone https://github.com/dawencaixukun/nextplayers.git
cd nextplayers
./gradlew assembleDebug
```

APK 输出在 `app/build/outputs/apk/debug/`。安装后进入「设置 → OpenList 设置」填入你的 OpenList 地址与账号，等待首次扫描完成即可。

## 构建

```bash
./gradlew assembleDebug          # 全量调试包
./gradlew ktlintCheck            # 代码风格检查
./gradlew test                   # 单元测试
```

## 致谢与许可

基于 [anilbeesetti/nextplayer](https://github.com/anilbeesetti/nextplayer)（GPL-3.0）定制，许可沿用其原许可证。

本项目只做「自己网盘、自己播放」的媒体工具，不提供任何内容源，也不绕过任何网盘的访问控制；请自行确认所播放内容的版权与当地法规。
