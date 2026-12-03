<div align="center">

# dialPlate

**纯本机零云端方案：将动态血糖（CGM）实时数据显示在华为手表表盘上**

[English](./README.md) | 简体中文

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
- **三合一本地数据接入**：
  - **CGM 通知栏监听**：默认实时解析「欧态健康」（`com.ottai.tag`）常驻通知（同时支持 `mmol/L`、`mg/dL`、中英文趋势词、自定义正则及最近 20 条原文抓包日志）。
  - **本地广播接收**：兼容接收 xDrip+ / AAPS 发出的 `com.eveningoutpost.dexdrip.BgEstimate` 本地广播。
  - **内嵌本地 Nightscout 服务**：内置 `http://127.0.0.1:17580/api/v1/entries` 轻量 HTTP 接收端，支持可选 `api-secret`（明文或 SHA-1）。
- **干净的日历滚动覆盖**：
  - 支持创建独立本地子日历 **「血糖监测」**，不弄脏工作/生活主日历（亦可一键切换为手机默认日历）。
  - 原地覆盖同一条事件，且固定 `HAS_ALARM = 0`（绝不触发日历响铃或震动）。
  - 支持配置有效期 TTL（默认 **15 分钟**），超时未更新自动结束撤下，避免断联后表盘残留旧值误导判断。
- **保活与断联双通道分离**：最低优先级静默保活通知（支持 App 内一键隐藏）与高优先级「15 分钟断联补发一次提醒」完全拆开，互不干扰。
- **全品牌机型识别与中英双语**：自动识别 8 大安卓 / 鸿蒙 4.x 品牌并给出对应保活路径与一键跳转，顶部支持 **跟随系统 / 中文 / English** 即时切换。

---

## 工作架构

```mermaid
flowchart LR
    CGM["CGM 传感器与官方 App (如欧态健康)"] --> N["通知栏监听 (com.ottai.tag)"]
    XD["xDrip+ / AAPS"] --> B["本地广播 (BgEstimate)"]
    NSApp["本地上传工具"] --> NS["本地 Nightscout (127.0.0.1:17580)"]

    N --> Pipe["GlucosePipeline (去重 / 算差值 / 判阈值)"]
    B --> Pipe
    NS --> Pipe

    Pipe --> Cal["CalendarSyncManager (15分钟滚动事件 / 无闹铃)"]
    Pipe --> Mon["StaleMonitorState (超时触发单次断联提醒)"]

    Cal --> SysCal["手机系统日历"]
    SysCal --> Health["华为运动健康 App"]
    Health --> Watch["GT 5 Pro 表盘 (最近日程)"]
```

---

## 平台与各品牌手机兼容矩阵

dialPlate 原生兼容 **Android 8.0+（API 26–35）** 与 **华为 HarmonyOS 4.x / EMUI**，打开即自动识别本机品牌并匹配专属保活指引：

| 平台 / 手机品牌 | 支持状态 | 建议后台与保活设置要点 |
| :--- | :---: | :--- |
| **小米 / 红米 / POCO**（澎湃 OS / MIUI） | ✅ 已真机验证 | 为「欧态健康」「华为运动健康」「dialPlate」设省电策略 **无限制** + **自启动**，并在多任务界面下拉加锁。 |
| **华为**（HarmonyOS 4.x / EMUI） | ✅ 完整支持 | 设置 → 应用和服务 → 应用启动管理 → **关闭自动管理**（全开自启动、关联启动、后台活动）。 |
| **荣耀**（MagicOS） | ✅ 完整支持 | 设置 → 应用 → 应用启动管理 → 改为 **手动管理**（全开 3 个后台开关），并在最近任务下拉锁定。 |
| **OPPO / 一加 / 真我**（ColorOS） | ✅ 完整支持 | 应用信息 → 耗电管理 → 开启 **允许完全后台行为** 与 **允许自启动**，并在多任务卡片锁定。 |
| **vivo / iQOO**（OriginOS / Funtouch） | ✅ 完整支持 | i管家 → 允许 **自启动** 与 **后台高耗电**，并在最近任务界面下拉锁定应用卡片。 |
| **三星**（One UI） | ✅ 完整支持 | 应用信息 → 电池 → 设为 **不受限制**，并将上述应用加入 **从不休眠的应用程序**。 |
| **魅族**（Flyme） | ✅ 完整支持 | 手机管家 → 权限管理 → 开启 **允许后台运行** 与 **自启动**，并在多任务列表锁定。 |
| **Google Pixel / 原生安卓通用** | ✅ 完整支持 | 应用信息 → 应用电池用量 → 设为 **不受限制**，保持华为运动健康日历权限与同步开启。 |
| **纯血鸿蒙 HarmonyOS NEXT (5/6)** | ⚠️ 需云端中转 | 系统禁止普通三方应用读取其他 App 通知（`@SystemApi`）。需结合欧态远程云监控中转，再由已签名 `CalendarKit` 应用拉取写日历。 |
| **iPhone (iOS)** | ⚠️ 需云端中转 | iOS 沙箱禁止读取其他 App 通知。需利用欧态「远程云监控」→ 轻量云端 Nightscout → iOS 快捷指令 / Sugarmate（`EventKit`）写系统日历。 |

---

## 表盘展示格式

日历事件标题故意**不带时间戳**，因为手表表盘的「最近日程」卡片底部会自动渲染本次有效时间段（`HH:mm-HH:mm`），整体排版最紧凑醒目：

| 状态场景 | 默认阈值范围 | 表盘显示文案 | 含义说明 |
| :--- | :---: | :--- | :--- |
| **正常血糖区间** | `3.9 – 10.0 mmol/L` | `6.4→ +0.2` | 当前 `6.4`，趋势平稳，较上一条上升 `+0.2` |
| **偏高提示** | `> 10.0 mmol/L` | `▲11.2↑ +0.5` | 自动加偏高前缀 `▲`，上升 `↑`，变化 `+0.5` |
| **偏低提示** | `< 3.9 mmol/L` | `▼3.6↓ -0.4` | 自动加偏低前缀 `▼`，下降 `↓`，变化 `-0.4` |
| **首次读数 / 间隔超 30 分** | — | `6.4→` | 无近期前值时不显示差值，避免误导 |
| **断联超过 15 分钟** | 可配置（`5–60 分钟`） | *（自动从表盘消失）* | 日程到点自动结束，并触发一次高优先级断联提醒 |

---

## 快速上手

1. **下载并安装 APK**：
   - 前往 [GitHub Actions](https://github.com/Zld1994/dialPlate/actions/workflows/build-apk.yml) 最新成功构建中下载 **`dialPlate-debug-apk`** 并安装到手机。
2. **授予基础权限**：
   - 打开 **dialPlate**（顶部可随时切换 **跟随系统 / 中文 / English**）。
   - 依次授予 **通知使用权**、**系统日历读写**、**通知发送权限** 与 **忽略电池优化**。
3. **（可选）一键隐藏常驻保活通知**：
   - Android 强制要求开启前台保活服务时必须绑定通知。
   - 点击权限卡里的 **「一键隐藏」**，在系统通道设置页**只关闭「后台保活状态（静默）」**，同时保持 **「血糖数据断联提醒」** 开启即可彻底净化状态栏。
4. **按本机品牌做好后台保活**：
   - 参照首页自动识别出的品牌指引（或点击 **「一键跳转本品牌后台 / 自启动设置」**），对 CGM 官方 App、华为运动健康与 dialPlate 放行后台。
5. **配置华为运动健康与 GT 5 Pro 表盘**：
   - 打开 **华为运动健康 App**：`设备 → 你的手表 → 设备设置 → 应用 → 日历` → 开启 **「将日历数据同步至手表」**。
   - 在 **GT 5 Pro** 上长按模块化表盘 → 自定义组件槽位 → 选择 **「日历 → 最近日程」**。
6. **一键测试验证**：
   - 在 dialPlate 中点击 **「测试写入 6.4→ +0.2」**，观察手表表盘刷新。
   - 如果手表未同步独立新建的「血糖监测」本地子日历，在下拉框切回手机默认主日历再测试一次即可。

---

## 三合一本地数据源说明

1. **CGM 通知栏监听（主通道）**：
   - 默认监听包名 `com.ottai.tag`（已针对实测 `4.9 mmol/L → · 更新时间：下午11:11` 及英文 `6.4 mmol/L ↗ · Updated: 11:11 PM` 等格式适配）。
   - 支持逗号分隔填写多个包名，并支持自定义正则表达式（第 1 捕获组）适配其他品牌 CGM 通知。
2. **本地广播（xDrip+ / AAPS）**：
   - 监听 `com.eveningoutpost.dexdrip.BgEstimate`（读取 `Extras.BgEstimate`、`Extras.BgSlopeName`、`Extras.Time`）。
3. **内嵌本地 Nightscout（`127.0.0.1`）**：
   - 默认监听地址 `http://127.0.0.1:17580/api/v1/entries`（支持 `GET /api/v1/status.json`、`GET /api/v1/entries.json`、`POST /api/v1/entries`）。
   - 可在手机本地或通过 ADB 终端测试推送：
     ```bash
     curl -X POST http://127.0.0.1:17580/api/v1/entries \
       -H "Content-Type: application/json" \
       -d '[{"type":"sgv","sgv":115,"direction":"FortyFiveUp"}]'
     ```

---

## 从源码构建与 CI

- **构建环境要求**：JDK 17、Android SDK（`compileSdk = 35`、`minSdk = 26`）、Gradle `8.10.2`。
- **运行单元测试并编译调试版 APK**：
  ```bash
  gradle testDebugUnitTest assembleDebug --stacktrace
  ```
- 编译产物输出路径：`app/build/outputs/apk/debug/app-debug.apk`。
- 每次推送到 `main` 分支或发起 Pull Request，都会通过 [build-apk.yml](.github/workflows/build-apk.yml) 自动运行单测并上传 APK 产物。

---

## 医疗安全提示

> [!WARNING]
> **dialPlate** 为非官方开源数据展示桥接工具，仅用于日常控糖趋势参考。智能手表蓝牙同步、手机系统省电调度与通知捕获均可能存在延迟或中断。**切勿仅依据手表显示数值决定胰岛素注射剂量或处理急症高低血糖**——所有治疗决策请务必以 CGM 官方 App 或指尖血糖仪为准。

---

## 参与贡献与开源协议

- 欢迎提交 Issue 与 Pull Request！贡献流程、CGM 通知样本提报与编码约定请查看 [CONTRIBUTING.md](./CONTRIBUTING.md)。
- 本项目基于 [MIT License](./LICENSE) 协议开源。
