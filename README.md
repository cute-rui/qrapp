# QRapp

[![Android](https://github.com/cute-rui/qrapp/actions/workflows/android.yml/badge.svg)](https://github.com/cute-rui/qrapp/actions/workflows/android.yml)
[![Vision integration](https://github.com/cute-rui/qrapp/actions/workflows/vision.yml/badge.svg)](https://github.com/cute-rui/qrapp/actions/workflows/vision.yml)

面向 Android 8.0 及以上的中文扫码、拍照翻译和看图问答应用。扫码无需账号、网络或 Google Play 服务。翻译和问答需要能接收图片的模型接口。

## 安装

[直接下载最新版 QRapp.apk](https://github.com/cute-rui/qrapp/releases/latest/download/QRapp.apk) · [SHA-256 校验文件](https://github.com/cute-rui/qrapp/releases/latest/download/SHA256SUMS) · [历史版本](https://github.com/cute-rui/qrapp/releases)

这是经过 R8 优化的预览包，使用该次 CI 的临时调试签名。不同运行的签名可能不同，无法覆盖安装时需先卸载旧版。卸载会移除保存的配置。请自行保留模型密钥。

## 使用

- **扫码**　对准二维码或条形码，连续识别到相同内容后显示结果。轻触画面对焦，双指缩放。底部中键暂停或继续。相册入口可以读取截图。链接需要点按后才会打开。
- **翻译**　拍照或从相册选图，拖动四角框选文字。目标语言默认是简体中文，可以改成任意目标语言。点「发送并翻译」。
- **问答**　拍照后框选物体，输入问题并发送。可以围绕同一选区追问，最多附带最近三轮对话。修改选区会清空上下文。点「重拍」重新开始。

### 添加荣耀控制中心快捷开关

1. 安装后打开 QRapp，允许使用相机。
2. 点击右上角设置，选择「添加『扫一扫』快捷开关」。在支持的 Android 13+ 设备上确认系统提示。新开关可能排在最后一页，左右滑动查找即可。
3. 如果没有弹窗，从屏幕右上角下滑打开控制中心，选择编辑菜单中的「编辑快捷开关」。长按 **扫一扫**，拖到常用区域并点「完成」。
4. 点击「扫一扫」可直接进入扫码模式。锁屏时需要先解锁。

具体布局受机型和 MagicOS 版本影响。应用使用 Android 的标准 TileService，系统控制是否显示第三方开关。参考[荣耀控制中心说明](https://www.honor.com/cn/support/content/zh-cn15848439/)和 [Android 快捷设置磁贴文档](https://developer.android.com/develop/ui/views/quicksettings-tiles)。

### 配置视觉模型

打开设置，填写完整 HTTPS 接口地址、模型 ID 和自己的 API Key。默认填入 [OpenAI GPT-4.1 mini](https://developers.openai.com/api/docs/models/gpt-4.1-mini) 的接口和名称。可以换成[阿里云百炼等兼容服务](https://help.aliyun.com/zh/model-studio/vision)，按服务商对应地域、工作空间的文档填写地址。模型必须支持 Chat Completions 的图文输入、Base64 JPEG 和文本回复。

| 字段 | 示例 |
| --- | --- |
| 完整地址 | `https://api.openai.com/v1/chat/completions` |
| 模型 | `gpt-4.1-mini` |
| API Key | 在手机上填写，仓库不提供密钥 |

只使用信任的服务。每次翻译或提问会将选区和相关文字发送给设置中显示的服务商，可能产生费用。更改地址时必须重新输入密钥。系统密钥库保护本机配置，设置页可以清除。发送后取消请求无法撤回服务商已收到的数据。

## 识别与资源控制

- 识别引擎是随安装包分发的 [ZXing-C++](https://github.com/zxing-cpp/zxing-cpp)，支持 QR、Micro QR、EAN-8/13、UPC-A/E、Code 39/93/128、ITF、Codabar、Data Matrix 和 PDF417。
- CameraX 请求 1280 × 720 分析流，实际分辨率由设备决定。直接读取 Y 平面，丢弃积压帧。相邻分析间隔至少 110 毫秒，普通画面每四帧进行一次更深入的识别。有候选时立即在下一帧复核，多个码优先取靠近中心的结果。反色重试复用单通道缓冲区，1280 × 720 画面最多使用 921,600 字节额外像素空间。
- 拍照模式不绑定扫码分析器，进入结果页或切到后台时解绑相机。相册走系统选择器，无需整库权限。发送时只编码选中区域，长边不超过 1600 像素，JPEG 质量 88，不复制原图 EXIF。应用不保存照片和扫码历史。
- 仅请求相机和网络权限。没有后台轮询、广告或应用内数据分析 SDK。

## GitHub Actions

仓库约定构建、测试和验证全部在 GitHub Actions 执行。Android 工作流使用 JDK 17、Gradle 8.13、Android SDK 36。提交或手动触发后进行单元测试、Lint、打包、签名及体积检查，再由 Android 11 和 15 模拟器执行设备测试。

`main` 分支推送或手动运行 Android 工作流时，两台模拟器测试通过后自动按 APK 版本号创建 GitHub Release。发布任务直接使用本次 CI 的 `QRapp.apk` 和 `SHA256SUMS`，并从公开下载链接取回文件逐字节比对。拉取请求和其他分支只运行检查。

- `reports` 提供单元测试和 Lint 报告。普通 CI 使用模拟模型响应。
- `device-30` 和 `device-35` 保存设备日志、截图和内存快照。合成样本和模拟器数据不等同于荣耀实机在暗光、运动等场景下的准确率或功耗。
- [Vision integration](https://github.com/cute-rui/qrapp/actions/workflows/vision.yml) 可在 main 手动触发。在 GitHub 运行器上启动 Qwen3-VL-2B，使用程序生成的测试卡验证真实翻译和视觉问答。此测试模型不会打入 APK。
