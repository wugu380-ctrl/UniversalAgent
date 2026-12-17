# 构建与复验

使用 JDK 17、Android SDK Platform 35 和 Build Tools 34.0.0。首次构建还需 Gradle 发行包、Google Maven 和 Maven Central 依赖。运行前核对 `ANDROID_HOME` 或在本地 `local.properties` 设置 `sdk.dir`。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assemblePreview
```

macOS 或 Linux 使用 `./gradlew`。预览版包名 `ai.universal.agent`，versionCode 16，最低 Android 8，支持 arm64-v8a、armeabi-v7a、x86_64。生成的非调试 APK 位于 `app/build/outputs/apk/preview/app-preview.apk`，使用构建者本机调试证书签名。自行编译的文件可能因签名、构建环境或版本控制信息而与发布附件字节不同。

## 离线语音资源

[下载语音依赖包](https://github.com/wugu380-ctrl/UniversalAgent/releases/download/v0.2.5-preview/UniversalAgent-0.2.5-speech.zip) 仅供构建使用，安装预览 APK 无需另装模型。Gradle 的 `:app:prepareSpeech` 会在构建时自动运行。缺少文件时从此版本下载 ZIP，校验后提取固定的五个文件。已存在的文件会逐个校验，校验失败即停止，不覆盖原文件。

- ZIP 的 SHA-256 为 `53cd37b8e6477076a96bd897e96b1cccac6189d1975160b98de90cb9420ab5f3`。
- 可手动把 `UniversalAgent-0.2.5-speech.zip` 放在仓库根目录，或传入 `'-PspeechZip=/absolute/path/UniversalAgent-0.2.5-speech.zip'`。
- 依赖已缓存时可加 `--offline`。签名文件、语音二进制、SDK 路径与构建缓存无需提交。

## 如何核对

- 在 Windows 上分别从本地 ZIP 离线构建、从 GitHub 公开仓库重新克隆并在线构建。两次均通过 265 项 JVM 测试，零失败、零跳过。在线构建自动下载并校验了语音包。测试包含本地模拟请求，不能代表所有服务商账号和套餐都可用。
- Android Lint 离线检查无报告，联网复验为 0 个错误、5 条依赖更新提示（`GradleDependency`），涉及 Compose BOM、Activity Compose、Lifecycle ViewModel Compose、Core KTX 和 ExifInterface。预览版保留已验证的版本。
- 仓库里的 Android 代码和运行资源对应 0.2.5 预览版。发布的 APK 沿用已安装试用过的预览构建，APK v2 签名、16 KB 对齐和包清单已核对。签名证书 SHA-256 为 `f6069dc0895bcf94d1abce34cde07a341e9438665dcac5663c1af9c7aad78aab`。
- 此前在 Android 13 模拟器使用独立接收器检查过闹钟、200 秒倒计时、取消后草稿保留、单个 PDF 临时只读交接。真实设备能发现的入口因系统而异。请勿把模拟接收器结果当作每款应用的执行保证。
- 如需重复语音测试，Windows 上准备普通话 SAPI、PowerShell 7、Python 和 NumPy，运行 `./tools/voice-tests/make.ps1`。合成音频仅用于 `:app:assemblePreviewAndroidTest`。将预览 APK 和测试 APK 装到隔离的 SDK 模拟器，运行 `adb -e shell am instrument -w ai.universal.agent.test/ai.universal.agent.voice.AsrProbe`。合成测试无法反映真实口音和环境噪声。
- 若想生成离线接入手册，运行 `python -m pip install --target build/guide-lib markdown-it-py==4.0.0` 和 `python tools/generate-provider-guide.py`。输入为 [0.2.1 适配记录](provider-audit-0.2.1.md)与四篇分章，输出在 `outputs/`。服务商政策请查最新官方文档。

## Third-party notices

- [sherpa-onnx 2.0.4](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v2.0.4) · `sherpa-onnx-static-link-onnxruntime-2.0.4.aar` · [Apache 2.0](../app/src/main/assets/licenses/sherpa-onnx-Apache-2.0.txt) · [Native notices](../app/src/main/assets/licenses/sherpa-onnx-NativeNotices.txt)
- [Zipformer bilingual zh/en](https://huggingface.co/csukuangfj/k2fsa-zipformer-bilingual-zh-en-t/tree/e2382758de9a0219b4efe682b95af30b399db3b8) · INT8 encoder and joiner, floating-point decoder and tokens · [Apache 2.0](../app/src/main/assets/licenses/asr-Apache-2.0.txt)
- ONNX Runtime · [MIT](../app/src/main/assets/licenses/onnxruntime-MIT.txt) · [Third-party notices](../app/src/main/assets/licenses/onnxruntime-ThirdPartyNotices.txt)
- [Provider icons and attribution](brands.md) · [Lobe Icons MIT](../app/src/main/assets/licenses/lobe-icons.txt)
- [Gradle Wrapper 8.9](https://github.com/gradle/gradle/tree/v8.9.0) · [Apache 2.0](https://github.com/gradle/gradle/blob/v8.9.0/LICENSE)

Third-party licenses apply to their respective components. This repository does not currently specify an open-source license for the original project code.
