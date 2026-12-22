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
