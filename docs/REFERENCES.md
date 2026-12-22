# 开源参考与方案来源 · 知遥整理

本项目（`QishuiMusicHelper-ZhiYao`）在设计与实现前调研了以下公开开源项目，并在此基础上用 **原生 Android Java + AccessibilityService** 重新实现为独立 APK，不依赖 Auto.js / Hamibot / GKD 运行时。

## 一、直接针对「汽水音乐看广告领会员」的开源项目

| 项目 | 地址 | 技术路线 | 借鉴点 |
| --- | --- | --- | --- |
| `qishui-AutoJs6-assistant` | https://github.com/lc168955-stack/qishui-AutoJs6-assistant | AutoJs6 + 无障碍 + 自实现 NCC 图像匹配 | 目标包名 `com.luna.music`；关键 Activity（`com.luna.biz.main.main.MainActivity`、`com.ss.android.excitingvideo.ExcitingVideoActivity`、`com.luna.biz.hybrid.dialog.AnimatedCommercialSheetDialog`）；「免费听 N 天」入口、广告页 SurfaceView 读不到控件、右上角「领取成功 ✕」胶囊 + 弹窗「领取奖励」两段式点击、比例坐标（0.924/0.073、0.500/0.552、0.500/0.613、0.500/0.9346）、墙钟计时与兜底超时、每日上限与连续失败退出 |
| `fuckqishuishui-miemie` | https://github.com/yangmiemie579/fuckqishuishui-miemie （Hamibot 市场：https://hamibot.com/marketplace/eHQbA） | Hamibot / Auto.js 脚本 | 「我的 → 福利中心 → 看广告 → 循环领取」的任务流拆分、开屏广告跳过、弹窗闭环确认、按 App 版本适配分支的思路 |

## 二、通用无障碍自动点击框架参考

| 项目 | 地址 | 协议 | 借鉴点 |
| --- | --- | --- | --- |
| GKD（搞快点） | https://github.com/gkd-kit/gkd | GPL-3.0 | 基于 `AccessibilityService` 的节点匹配 + 条件触发 + 点击执行；规则化、按需触发、只作用于指定包名，最小化误触 |
| TapClick | https://github.com/LGH1996/TapClick | 开源 | 优先控件匹配、其次坐标匹配的降级策略；对系统界面/输入法谨慎处理，避免误判 |
| AutoJs6 | https://github.com/SuperMonster003/AutoJs6 | MPL-2.0（已归档，最终 6.8.1） | `AccessibilityServiceUsher` 无障碍服务模型；`canPerformGestures` 手势点击能力 |
| OpenAuto.js | https://github.com/openautojs/OpenAutoJs | 开源 | 基于控件与基于坐标两类自动化操作的划分依据 |

## 三、本项目的实现取舍

1. **不依赖外部脚本运行时**：参考项目多运行在 AutoJs6 / Hamibot 中，需要用户另装运行时并授予权限；本项目直接编译成独立 APK，安装即用。
2. **控件优先 + 比例坐标兜底**：与 GKD / TapClick 一致。能读到「免费听 / 跳过 / 领取奖励」等节点时直接 `ACTION_CLICK`；广告页为 `SurfaceView` 渲染、控件树为空时，用 `dispatchGesture` 按比例坐标点击。
3. **墙钟计时 + 节点轮询**：广告倒计时胶囊在部分版本中不可读，因此采用「最短等待 + 周期轮询可领取节点 + 超时兜底点击」的组合，避免固定傻等或过早点击。
4. **比例坐标可配置**：不同机型分辨率差异大，界面提供 x/y 比例输入与「测试点击」，无需改代码重编译。
5. **署名与可审计**：全部源码开放，界面、通知、日志、README 与许可证均带「知遥」署名，不联网、不上传任何账号或隐私数据。

> 说明：开源参考项目仅用于技术方案学习；本实现未复制其源码，未使用其模板图或二进制资源。自动化操作可能违反目标 App 的用户协议，请仅用于个人学习研究，见 README 免责声明。

## 四、实际脚本逐条对照（v1.1.0 补强）

已直接读取两份开源脚本原文（`index.x300pro.js` v6、`index.js` v1.0.4），将以下经过真机验证的策略补进本项目：

| 开源脚本做法 | 本项目对应实现 |
| --- | --- |
| `findVisibleFreeListen()` 只接受屏幕内、高度 ≥30 的「免费听」节点 | `collect()` 中 `s.freeListen` 增加 `Rect` 可见性与高度过滤 |
| 找不到可见入口时固定坐标 `(0.774, 0.815)` 兜底 | `Config.KEY_FREE_X/Y`，连续 12s 无入口时自动兜底，可在高级坐标区调整 |
| 启动后 1.5~2.5s 右上角盲点跳过开屏 `(0.88, 0.058)` | `process()` 中 `S_LAUNCH` 阶段盲点跳过 |
| 每次坐标点击前 `currentPackage() !== APP_PACKAGE` 则拒绝 | `tapAutoRatio()` 包名安全锁 |
| 连播奖励页处理 | 实测本机连播仍在同一 `ExcitingVideoActivity`，改为等待下一支「领取成功」，避免盲点 `(0.5,0.55)` 误触广告内容 |
| 直播间「更多直播」→ 右上角退出 `(0.92, 0.065)` + 返回键兜底 | `s.live` 节点检测与右上角退出 |
| 单支广告实测 18~23s，超时 50s 兜底点击 | 墙钟到达 `minWait()`（默认 24s）即领取，50s 仅兜底 |
| `inAd()` 只认 `ExcitingVideoActivity`，两段式点击间隔 2000ms | `isAdActivity()` 严格匹配 `excitingvideo/rewardvideo`；`isAdLoading()` 单独识别 `com.luna.biz.ad.view.container.AdActivity`，加载页**不执行任何领取点击**（否则会误开第三方应用）；`KEY_INTERVAL_MS` 默认 2000ms 并自动迁移旧配置 |
| 坐标按比例复用，不同机型需重新实测 | 本机 1080×2400 实测胶囊中心 `y≈0.060`，开源 1260×2800 的 `0.073` 在本机点空，已修正并做配置迁移 |
| 连播广告需要重置领取状态继续下一支 | 修复 `claiming` 标志在连播时不复位的 bug（否则只领一支就停）；连播时重置 `claiming=false` 并重新计时 |
| 关键 Activity 与 SurfaceView 广告页无法读控件 | 墙钟计时 + 节点轮询 + 超时兜底；另实现可选的 MediaProjection NCC 实时检测（默认关闭，避免 HyperOS 授权关闭无障碍） |

> 开源脚本使用 AutoJs6 的 `images.captureScreen()` 做 NCC 模板匹配来精确识别「领取成功」。本项目现已通过 `MediaProjection` 前台服务（`CaptureService`，`foregroundServiceType=mediaProjection`）取得截屏能力，在 `ScreenDetector` 中实现了同样的 **NCC + 位移搜索 + 连续两次命中判定**，模板 `res/raw/tpl_claim.png` 由本项目在真机 1080×2400 上自行裁剪并按屏幕比例缩放；未授权截屏时仍自动退回「墙钟计时 + 节点轮询 + 超时兜底」。
