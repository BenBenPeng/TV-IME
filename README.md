# TV极简输入法

<p align="center"><img src="app/src/main/res/drawable-nodpi/tvime_logo.webp" width="112" alt="TV-IME Logo"></p>

<p align="center">
  <b>简体中文</b> | <a href="README_EN.md">English</a>
</p>

[![Release](https://img.shields.io/github/v/release/BenBenPeng/TV-IME?color=2563eb&label=Release)](https://github.com/BenBenPeng/TV-IME/releases)
[![Downloads](https://img.shields.io/github/downloads/BenBenPeng/TV-IME/total?color=059669&label=Downloads)](https://github.com/BenBenPeng/TV-IME/releases)
[![Build](https://github.com/BenBenPeng/TV-IME/actions/workflows/build.yml/badge.svg)](https://github.com/BenBenPeng/TV-IME/actions)
[![License](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android%20TV%205.0%2B-orange.svg)](#安装与启用adb)

为电视打造的离线极简安全输入法。**目前已知最小的电视中文输入法：约 100KB！** 离线中文拼音、英文输入、遥控器操作，还支持手机扫码跨屏输入，一样不少。

---

## 1.0.6 更新

- 设置页新增 ADB 备用启用说明，自动填入电视局域网 IP，方便 Fire TV 等设备直接切换输入法。
- 中英文说明统一字号，白色命令块左对齐，显示在二维码上方；保留原二维码和设置按钮。
- 约 100KB，原包名、签名及 Android 5.0+ 支持不变，可直接覆盖升级。

## 1.0.5 更新

- APK 约 100KB，R8 去除未使用代码与资源，词库无损压缩，保留全部原有功能。
- Shift 使用更小的实心上箭头，锁定为黄色；退格键显示「删除」，逐字删除功能不变。
- 保留手机扫码输入、原 Logo 与 Android 5.0+ 支持。

## 1.0.4 更新

- 中/英、全/半键与「符号」键字号统一，当前模式黄色，切换时仅变色。
- 顶部提示明确标注菜单键切换中英文或全半角。

## 1.0.3 更新

- 字母、数字和中英文标点键帽增至 18sp；中文功能键、候选词及键盘布局保持原样。
- 长按字母弹出的大写保持 18sp，弹框采用独立蓝灰底色。
- 新增轻量卡通键盘应用 Logo。
- 保持原有离线词库、默认英文和手机扫码输入，不引入语音或额外词库，APK 小于 1 MB。

---

## 无法打开输入法设置？使用 ADB 直接启用（Fire TV 等设备）

如果电视无法打开输入法设置、无法选择第三方输入法（例如 Fire TV），安装本应用后，可以通过 ADB 直接将 **TV极简输入法设为默认输入法**。

在电视上开启 ADB 调试，将电脑与电视连接至同一局域网。以 Fire TV 为例（将 `192.168.1.100` 替换为电视实际 IP 地址）：

```bash
adb connect 192.168.1.100:5555
adb -s 192.168.1.100:5555 shell settings get secure default_input_method
adb -s 192.168.1.100:5555 shell ime enable com.tv.ime/.TvImeService
adb -s 192.168.1.100:5555 shell ime set com.tv.ime/.TvImeService
adb -s 192.168.1.100:5555 shell settings get secure default_input_method
```

出现 `com.tv.ime/.TvImeService` 即表示切换成功。首次连接时，如电视弹出 ADB 授权提示，请选择允许。原输入法无需卸载；如需恢复，可使用 `adb shell ime set` 加上切换前记录的输入法 ID。

已在 Fire TV Stick 4K Max 第二代（Fire OS 8）验证默认输入法切换成功。应用自带的专用键盘不一定受系统默认输入法设置影响。更多连接步骤参见 [Amazon 官方 ADB 指南](https://developer.amazon.com/docs/fire-tv/connecting-adb-to-device)。

---

## 界面与功能预览

### 1. 紧凑 1/3 屏三栏大屏键盘
![TV-IME 大屏键盘界面预览](docs/images/tv-keyboard-preview.svg)

### 2. 手机扫码跨屏输入 & 核心亮点
![TV-IME 手机扫码与核心特性预览](docs/images/features-overview.svg)

---

## 核心特性

| 功能模块 | 说明 |
| :--- | :--- |
| **紧凑 1/3 屏大屏 UI** | 左侧常驻扫码卡片 + 数字区 + 8 列字母/符号区 + 双行确定键，高度约占 1/3 屏幕，不遮挡上方搜索结果。 |
| **遥控器方向键深度接管** | 呼出输入法后完整接管方向键、确定键、删除键与返回键，键盘内部 4×12 虚拟光标无缝滑行，绝不串回底层 App。 |
| **离线中文拼音（全拼 + 简拼）** | 支持多字连续全拼动态切分（如 `huangyan` → `谎言`）、无限长逐音节连续选字，以及高频首字母简拼联想（如 `hy` → 谎言/欢迎/海洋，`wm` → 我们/完美/外卖）。 |
| **Shift 大写锁定** | 按 Shift 切换大小写，长按字母可单次输入大写。 |
| **局域网手机扫码跨屏输入** | 内置极轻量 HTTP 服务（端口 `16888`），iPhone 相机 / 微信扫码即开网页，支持打字、粘贴长网址，以及退格/清空/搜索/收起键盘控制。 |
| **中英文符号独立区分** | 符号面板支持一键切换 **`中文符号`**（全角标点）与 **`英文符号`**（半角符号），顶部状态栏清晰标识当前模式。 |

---

## 工作原理

```mermaid
flowchart LR
    TV["📺 Android TV 输入框"]
    IME["TV-IME 核心服务"]
    PY["离线拼音切分引擎<br/>全拼 / 简拼 / 词库"]
    LAN["局域网 HTTP 服务 :16888<br/>二维码扫码跨屏网页"]
    PHONE["📱 手机浏览器 / 微信"]

    PHONE -- "扫码打字 / 粘贴" --> LAN
    LAN --> IME
    PY --> IME
    IME -- "InputConnection 实时上屏" --> TV
```

---

## 安装与启用（ADB）

1. 前往 [**Releases 页面**](https://github.com/BenBenPeng/TV-IME/releases/latest) 下载最新版 `TV-IME-*.apk`。
2. 通过 ADB 安装并启用：

```bash
adb install -r TV-IME-1.0.6.apk
adb shell ime enable com.tv.ime/.TvImeService
adb shell ime set com.tv.ime/.TvImeService
```

> 也可将 APK 拷贝至 U 盘在电视端安装，随后进入 **设置 → 系统 → 语言与输入法** 启用「TV极简输入法」并设为默认。

---

## 遥控器操作指南

- **方向键**：在 4×12 键盘网格中自由移动（字母区与数字区左右互通）；输入拼音后，在第一行按 **「上」** 进入顶部候选词栏选字。
- **确认键**：短按输入字母 / 选词；长按字母弹出大写，按上键再确定。Shift 锁定大写，再按恢复小写；菜单切换中英文或全半角。
- **返回键**：有未上屏拼音时逐个删字母 → 符号模式下退出符号页 → 收起输入法。

---

## 云端编译（GitHub Actions）

本仓库已内置 [.github/workflows/build.yml](.github/workflows/build.yml)，无需本地配置 Android SDK：
1. Fork 本仓库并推送代码到 `main` 分支，或在 **Actions** 页面手动点击 **Run workflow**；
2. 云端直接编译轻量 APK；
3. 推送 `v*` 标签（如 `git tag v1.0 && git push origin v1.0`）时会自动发布 GitHub Release 并附带 APK 安装包。

---

## 开源协议

本项目基于 [MIT License](LICENSE) 开源。

---

## 参考与致谢

本项目源于 [SonyTV-IME](https://github.com/alexfan0323-spec/SonyTV-IME)，经过功能重构及 R8 深度精简优化，现已作为独立项目维护。感谢原作者的开源贡献，保留原 MIT 许可证及版权声明。
