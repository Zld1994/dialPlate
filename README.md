# dialPlate

将**欧态动态（Ottai CGM）**等连续血糖监测（CGM）数据纯本机桥接写入系统日历，并在 **HUAWEI WATCH GT 5 Pro** 等智能手表原生表盘「最近日程」位置常驻展示的工程与工具。

A 100% local, zero-cloud Android bridge that syncs real-time CGM glucose readings (Ottai / xDrip+ / local Nightscout) into your system calendar so Huawei Watch GT 5 Pro and compatible watch faces can display glucose persistently via the **Next Schedule** complication.

---

## 核心特性 / Highlights

- **纯本机零云端 / 100% Local Zero-Cloud**：不依赖任何外部云服务器，断网或无信号环境也可正常工作。
- **三合一本地输入 / 3-in-1 Local Ingestion**：
  1. **CGM 通知监听**：默认监听 `com.ottai.tag`（兼容中英文读数、各类趋势箭头与英文趋势描述、自定义包名与正则）。
  2. **本地广播**：兼容 xDrip+ / AAPS `com.eveningoutpost.dexdrip.BgEstimate`。
  3. **本地 Nightscout HTTP**：内置 `http://127.0.0.1:17580/api/v1/entries` 接收端点。
- **独立日历滚动覆盖 / Rolling Calendar Sync**：支持创建独立本地子日历「血糖监测 / Glucose Monitor」（亦可切换为主日历），单条事件原地更新、无闹铃、15 分钟无新读数自动过期撤下。
- **全品牌适配与保活引导 / Multi-Brand Detection & OEM Guides**：自动识别 **小米/红米/POCO、华为（HarmonyOS 4.x / EMUI）、荣耀、OPPO/一加/真我、vivo/iQOO、三星、魅族、Pixel/原生安卓**，给出对应设置路径与一键跳转。
- **一键隐藏常驻通知 / One-Tap Hide Keep-Alive**：将后台保活与 15 分钟断联告警拆分为独立通道，可在 App 内一键打开系统通道设置只隐藏静默常驻通知，同时保留断联提醒。
- **中英双语 / EN & ZH i18n**：内置「跟随系统 / 中文 / English」即时切换。

---

## 各系统平台支持矩阵 / Platform Compatibility

| 平台 / Platform | 支持方式 / Support Status | 说明 / Notes |
| :--- | :---: | :--- |
| **Android 全品牌（API 26+）**<br>小米、OPPO、vivo、荣耀、三星、魅族、Pixel 等 | ✅ **完整支持** | 同一 APK 开箱即用，自动识别机型并提供专属保活与自启动跳转 |
| **华为 HarmonyOS 4.x / EMUI** | ✅ **完整支持** | 兼容 Android APK，内置华为「应用启动管理」专属指引 |
| **纯血鸿蒙 HarmonyOS NEXT (5/6)** | ⚠️ **需云中转方案** | 系统禁止普通三方应用读取其他 App 通知，需结合欧态「远程云监控」中转至云端再由已签名鸿蒙 NEXT 应用写入 `CalendarKit` |
| **iPhone (iOS)** | ⚠️ **需云中转方案** | iOS 沙箱禁止读取其他 App 通知且限制本地常驻服务，需通过欧态「远程云监控」→ 轻量云端 Nightscout 中转 → iOS 快捷指令 / Sugarmate 写入系统日历 |

---

## 构建与安装 / Build & Install

每次推送至 `main` 分支都会触发 [build-apk.yml](.github/workflows/build-apk.yml) 自动执行单元测试并构建调试安装包：

1. 运行 `gradle testDebugUnitTest assembleDebug`
2. 产出的 APK 作为工作流产物 **`dialPlate-debug-apk`** 上传，可在 GitHub Actions 页面或通过 `gh run download` 下载安装。

### 快速配置 / Quick Setup
1. 安装并打开 `dialPlate`（可在顶部切换 **跟随系统 / 中文 / English**）。
2. 授予 **通知使用权**、**系统日历读写**、**通知发送权限** 与 **忽略电池优化**。
3. （可选）点击 **「一键隐藏」**，在系统通道页仅关闭 **「后台保活状态（静默）」** 即可去除状态栏常驻通知，同时保留断联震动提醒。
4. 按首页识别出的手机品牌指引，为「欧态健康」「华为运动健康」「dialPlate」开启后台无限制与自启动，并在华为运动健康开启手表日历同步。
5. 点击 **「测试写入 6.4→ +0.2」**，确认 GT 5 Pro 表盘「最近日程」正常刷新。

> **安全提示 / Medical Disclaimer**：手表同步与桥接链路存在系统调度或蓝牙传输延迟，腕上数值仅作日常趋势参考，胰岛素注射或高/低血糖处理请务必以 CGM 官方 App 或指尖血糖仪为准。
