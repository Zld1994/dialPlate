<div align="center">

# dialPlate

**纯本机零云端方案：将动态血糖（CGM）实时数据显示在华为手表表盘上**

[English](./README.md) | 简体中文

[![Latest Release](https://img.shields.io/github/v/release/Zld1994/dialPlate?color=1B6B46&label=Release)](https://github.com/Zld1994/dialPlate/releases/latest)
[![Build Debug APK](https://github.com/Zld1994/dialPlate/actions/workflows/build-apk.yml/badge.svg)](https://github.com/Zld1994/dialPlate/actions/workflows/build-apk.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-1B6B46.svg)](./LICENSE)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20%7C%20HarmonyOS%204.x-3DDC84.svg)](#平台与各品牌手机兼容矩阵)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF.svg)](./app/build.gradle.kts)
[![Watch](https://img.shields.io/badge/实测机型-HUAWEI%20WATCH%20GT%205%20Pro-black.svg)](#快速上手)

</div>

---

## 项目简介

诸如 **HUAWEI WATCH GT 5 Pro** 等轻量级智能手表（Lite Wearable / HarmonyOS）出于系统与续航限制，不允许第三方 `.hwt` 表盘或后台轻应用直接联网拉取外部 CGM 血糖数据。

**dialPlate** 采用 **100% 纯本机、零云服务器** 的方式解决这一痛点：在手机本地实时采集动态血糖数据，将其以一条**无闹铃、可自动过期**的滚动日程写入系统日历（如 `6.4→ +0.2`），再通过华为运动健康秒级同步到 GT 5 Pro 原生表盘的 **「最近日程」** 复杂功能位实现抬腕常驻查看。

---

## 核心特性

- **100% 纯本机零云端闭环**：无需自建服务器、VPS 或任何第三方云端中转，断网或无信号环境下依然正常运行。
- **四合一本地数据接入**：
  - **CGM 通知栏监听**：支持前缀通配（`com.ottai.*`、`com.microtech.aidexx*`），同时解析普通文本与 `RemoteViews`，支持 `mmol/L`、`mg/dL`、中英文趋势词、缺箭头自动按斜率推算、自定义正则及日志一键分享。
  - **Juggluco 原生广播（`glucodata.Minute`）**：接收 1 分钟 BLE 实时流，一次打通 **雅培 Libre 1/2/3、硅基动感 GS1/GS3、Dexcom G7/ONE+、微泰 AiDEX X/LinX**。
  - **xDrip+ / AAPS 本地广播（`BgEstimate`）**：兼容 `com.eveningoutpost.dexdrip.BgEstimate`（严格按 `mg/dL` 换算）。
  - **内嵌本地 Nightscout 服务**：内置 `http://127.0.0.1:17580`（`/api/v1/entries`、`entries/current.json`、`status.json`），支持端口冲突检测并可一键切换至 `17590`。
- **「表盘显示跨度」与「断联提醒阈值」彻底解耦**：
  - **表盘显示跨度**（`2–60 分钟`，5 分钟传感器默认 **`6 分钟`**）：比采样周期多留 1 分钟同步缓冲，避免每次同步间隙表盘闪空，同时底部时间段贴合真实采样时刻。
  - **断联提醒阈值**（`5–180 分钟`，默认 **`15 分钟`**）：基于独立心跳时间 `lastSeenAtMs` 判定，血糖连续平稳不误报，真断联才震动提醒一次。
  - **1 分钟数据源写入节流**：1 分钟节奏自动启用 `90 秒` 日历写入节流，避免高频写日历耗电，同时不影响断联心跳。
- **独立通知频道与全品牌引导**：静默保活通知支持一键隐藏（不影断联报警），自动识别 8 大安卓 / 鸿蒙 4.x 品牌并内置 **跟随系统 / 中文 / English** 即时切换。

---

## 工作架构

```mermaid
flowchart LR
    CGM["CGM 官方 App (如欧态 / 微泰 AiDEX X)"] --> N["通知栏监听 (支持包名前缀通配)"]
    JG["Juggluco (tk.glucodata)"] --> JM["本地广播 (glucodata.Minute)"]
    XD["xDrip+ / AAPS"] --> B["本地广播 (BgEstimate)"]
    NSApp["本地上传工具"] --> NS["本地 Nightscout (127.0.0.1:17580/17590)"]

    N --> Pipe["GlucosePipeline (去重 / 斜率箭头 / 写入节流)"]
    JM --> Pipe
    B --> Pipe
    NS --> Pipe

    Pipe --> Cal["CalendarSyncManager (周期+1分滚动事件 / 无闹铃)"]
    Pipe --> Mon["StaleMonitorState (lastSeenAtMs -> 单次断联提醒)"]

    Cal --> SysCal["手机系统日历"]
    SysCal --> Health["华为运动健康 App"]
    Health --> Watch["GT 5 Pro 表盘 (最近日程)"]
```

---

## 多品牌 CGM 支持矩阵

| CGM 品牌 / 数据中枢 | Android 包名 | 采样节奏 | 官方通知含实时数值 | 推荐接入通路 | 支持层级 |
| :--- | :--- | :---: | :---: | :--- | :---: |
| **欧态健康（中国版）** | `com.ottai.tag`（专业版 `.professional`） | 5 分钟 | ✅ 已实测（`4.9 mmol/L →`） | 官方通知栏直抓 | **Tier A** |
| **Juggluco** | `tk.glucodata` | **1 分钟** | ✅ 开源多品牌中枢 | `glucodata.Minute` 本地广播 | **Tier A** |
| **xDrip+ / AAPS** | `com.eveningoutpost.dexdrip` | 5 分钟 | ✅ 开源中枢 | `BgEstimate` 本地广播 | **Tier A** |
| **欧态国际版 / Syai X1** | `com.ottai.seas` / `com.syai.tag` | 5 分钟 | 🟡 待真机样本 | 通知栏直抓（`com.ottai.*` / `com.syai.*`） | **Tier B** |
| **微泰动泰 AiDEX X / LinX** | `com.microtech.aidexx*` | 1 分钟（有效 ~2.3m） | 🟡 `RemoteViews`（无箭头） | 通知直抓（自动推算箭头）或 Juggluco | **Tier B** |
| **硅基动感 GS1 / GS3** | `com.sisensing.*` | 5 分钟（GS1 原始 1m） | ❌ 仅图标与告警 | **Juggluco (`glucodata.Minute`)** | **Tier C** |
| **雅培瞬感 Libre 1/2/3** | `com.freestylelibre.app.*` | 1 分钟（BLE） | ❌ 仅 NFC / 告警 | **Juggluco (`glucodata.Minute`)** | **Tier C** |
| **Dexcom G6/G7/ONE/ONE+/Stelo** | `com.dexcom.*` | 5 分钟 | ❌ 仅锁屏卡片 | **xDrip+ / Juggluco 本地广播** | **Tier C** |
| **鱼跃安耐糖** | `com.yuwell.cgm` / `.oversea` | 3 分钟 | ❌ 不暴露实时值 | 本地 Nightscout / 云端上传器 | **Tier D** |
| **三诺爱看 i3/i6** | `com.sino.care` / `com.sinocare.*` | 3 分钟 | ❌ 仅告警/语音 | 本地 Nightscout / Patched xDrip | **Tier D** |
| **美奇 EasySense / TouchCare** | `com.medtrum.*` | 2 分钟 | 🟡 尚无确证 | 本地 Nightscout / 待真机通知样本 | **Tier D** |
| **Ottai Share / LibreLinkUp** | `com.ottai.share` / `org.nativescript.LibreLinkUp` | 云同步 | — | 纯云端亲友看数端（非本地数据源） | **不适用** |

> [!TIP]
> 如果你在使用 **Tier B**（或其它未知）CGM 品牌，开启通知使用权后可在日志卡片点击 **「分享」**，通过 **CGM Adapter Request** Issue 提交脱敏后的原文样本，我们会尽快为你升级适配！

---

## 平台与各品牌手机兼容矩阵

dialPlate 原生兼容 **Android 8.0+（API 26–35）** 与 **华为 HarmonyOS 4.x / EMUI**，打开即自动识别本机品牌并匹配专属保活指引：

| 平台 / 手机品牌 | 支持状态 | 建议后台与保活设置要点 |
| :--- | :---: | :--- |
| **小米 / 红米 / POCO**（澎湃 OS / MIUI） | ✅ 已真机验证 | 为 CGM 官方 App、「华为运动健康」「dialPlate」设省电策略 **无限制** + **自启动**，并在多任务界面下拉加锁。 |
| **华为**（HarmonyOS 4.x / EMUI） | ✅ 完整支持 | 设置 → 应用和服务 → 应用启动管理 → **关闭自动管理**（全开自启动、关联启动、后台活动）。 |
| **荣耀**（MagicOS） | ✅ 完整支持 | 设置 → 应用 → 应用启动管理 → 改为 **手动管理**（全开 3 个后台开关），并在最近任务下拉锁定。 |
| **OPPO / 一加 / 真我**（ColorOS） | ✅ 完整支持 | 应用信息 → 耗电管理 → 开启 **允许完全后台行为** 与 **允许自启动**，并在多任务卡片锁定。 |
| **vivo / iQOO**（OriginOS / Funtouch） | ✅ 完整支持 | i管家 → 允许 **自启动** 与 **后台高耗电**，并在最近任务界面下拉锁定应用卡片。 |
| **三星**（One UI） | ✅ 完整支持 | 应用信息 → 电池 → 设为 **不受限制**，并将上述应用加入 **从不休眠的应用程序**。 |
| **魅族**（Flyme） | ✅ 完整支持 | 手机管家 → 权限管理 → 开启 **允许后台运行** 与 **自启动**，并在多任务列表锁定。 |
| **Google Pixel / 原生安卓通用** | ✅ 完整支持 | 应用信息 → 应用电池用量 → 设为 **不受限制**，保持华为运动健康日历权限与同步开启。 |
| **纯血鸿蒙 HarmonyOS NEXT (5/6)** | ⚠️ 需云端中转 | 系统禁止普通三方应用读取其他 App 通知（`@SystemApi`）。需结合云端 Nightscout 中转，再由已签名 `CalendarKit` 应用写日历。 |
| **iPhone (iOS)** | ⚠️ 需云端中转 | iOS 沙箱禁止读取其他 App 通知。需利用云端 Nightscout 中转 → iOS 快捷指令 / Sugarmate（`EventKit`）写系统日历。 |

---

## 表盘展示与时间窗设计

日历事件标题故意**不带时间戳**，因为手表表盘的「最近日程」卡片底部会自动渲染本次有效时间段（`HH:mm-HH:mm`），整体排版最紧凑醒目：

| 状态场景 | 默认阈值范围 | 表盘显示文案 | 含义说明 |
| :--- | :---: | :--- | :--- |
| **正常血糖区间** | `3.9 – 10.0 mmol/L` | `6.4→ +0.2` | 当前 `6.4`，趋势平稳，较上一条上升 `+0.2` |
| **偏高提示** | `> 10.0 mmol/L` | `▲11.2↑ +0.5` | 自动加偏高前缀 `▲`，上升 `↑`，变化 `+0.5` |
| **偏低提示** | `< 3.9 mmol/L` | `▼3.6↓ -0.4` | 自动加偏低前缀 `▼`，下降 `↓`，变化 `-0.4` |
| **首次读数 / 间隔超 30 分** | — | `6.4→` | 无近期前值时不显示差值，避免误导 |
| **超过显示跨度（如 6 分钟）** | `采样周期 + 1 分钟` | *（自动从表盘消失）* | 掉线后不残留旧值误导判断；**15 分钟** 未恢复发单次断联提醒 |

> [!NOTE]
> 对 5 分钟采样一次的传感器，**不能**把日历跨度直接设为正好的 `5 分钟`：华为运动健康同步到手表存在 5–30 秒常规延迟，设为 5 分钟会导致每个周期都周期性闪空。留 **1 分钟缓冲（即 `6 分钟`）** 是兼顾“不闪屏”和“时间不失真”的最佳值。

---

## 快速上手

1. **下载并安装 APK**：
   - 前往 [GitHub Releases](https://github.com/Zld1994/dialPlate/releases/latest) 直接下载正式签名版 **`dialPlate-vX.Y.Z-release.apk`** 并安装（无需登录 GitHub；后续新版本支持直接覆盖升级且保留配置）。
   - *（可选）*如需体验最新开发测试包，可在 [GitHub Actions](https://github.com/Zld1994/dialPlate/actions/workflows/build-apk.yml) 下载 `dialPlate-debug-apk`。首次从 Debug 版切换至正式签名 Release 版前需先卸载旧版一次。
2. **选择你的 CGM 品牌预设**：
   - 在配置卡选择对应预设（如 **欧态 M8/M9 · 5 分钟** 或 **Juggluco · 1 分钟**），自动填充日历跨度、断联阈值与包名规则。
   - 若搭配 **Juggluco**：在 Juggluco 菜单 `设置 → Glucodata 广播` 中勾选 **dialPlate**；若同时开了 Juggluco Web 服务器导致 `17580` 端口冲突，点界面提示的 **「改用 17590」** 即可。
3. **授予基础权限并隐藏常驻通知**：
   - 授予 **通知使用权**（使用广播预设可跳过）、**系统日历读写**、**通知发送权限** 与 **忽略电池优化**。
   - 点击 **「一键隐藏」**，在系统通道页只关闭 **「后台保活状态（静默）」**，保留 **「血糖数据断联提醒」**。
4. **配置华为运动健康与 GT 5 Pro 表盘**：
   - 打开 **华为运动健康 App**：`设备 → 你的手表 → 设备设置 → 应用 → 日历` → 开启 **「将日历数据同步至手表」**。
   - 在 **GT 5 Pro** 上长按模块化表盘 → 自定义组件槽位 → 选择 **「日历 → 最近日程」**。
   - **共存提示**：欧态健康自身也声明了日历权限，建议优先使用 dialPlate 创建的独立子日历 **「血糖监测」**，避免日程互相抢占表盘槽位。
5. **一键测试验证**：
   - 点击 **「测试写入 6.4→ +0.2」**，确认手表表盘正常刷新。

---

## 从源码构建与 CI

- **构建环境要求**：JDK 17、Android SDK（`compileSdk = 35`、`minSdk = 26`）、Gradle `8.10.2`。
- **运行单元测试并编译调试版 APK**：
  ```bash
  gradle testDebugUnitTest assembleDebug --stacktrace
  ```
- 每次推送到 `main` 分支或发起 Pull Request，都会通过 [build-apk.yml](.github/workflows/build-apk.yml) 自动运行单测并上传 APK 产物。
- 推送 `v*` 版本标签时，会自动触发 [release.yml](.github/workflows/release.yml) 运行单测、构建并校验正式签名 Release APK、生成 `SHA256SUMS.txt` 并发布 GitHub Release。

---

## 医疗安全提示

> [!WARNING]
> **dialPlate** 为非官方开源数据展示桥接工具，仅用于日常控糖趋势参考。智能手表蓝牙同步、手机系统省电调度与通知捕获均可能存在延迟或中断。**切勿仅依据手表显示数值决定胰岛素注射剂量或处理急症高低血糖**——所有治疗决策请务必以 CGM 官方 App 或指尖血糖仪为准。

---

## 参与贡献与开源协议

- 欢迎提交 Issue 与 Pull Request！贡献流程、CGM 通知样本提报与编码约定请查看 [CONTRIBUTING.md](./CONTRIBUTING.md)。
- 本项目基于 [MIT License](./LICENSE) 协议开源。
