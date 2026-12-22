# 汽水音乐免费听助手 · 知遥（QishuiMusicHelper-ZhiYao）

> **署名：知遥（ZhiYao）** · 版本 **v1.0.0** · 开源免费 · 独立 Android APK（无需 Auto.js / Hamibot / GKD 运行时）
>
> 基于 Android 无障碍服务，在汽水音乐（`com.luna.music`）内自动完成「看广告 → 领取免费听 / 会员时长」的重复点击流程。不联网、不上传任何账号或隐私数据、不修改目标 App 本体。

## 一、直接安装

1. 下载现成 APK：[`dist-zhiyao/QishuiMusicHelper-v1.0.0-ZhiYao.apk`](dist-zhiyao/QishuiMusicHelper-v1.0.0-ZhiYao.apk)（已用 `CN=ZhiYao` 证书签名，v2/v3 签名校验通过）。
2. 安装到 Android 7.0（API 24）及以上设备；系统提示「未知来源应用」时选择允许。
3. 打开「汽水音乐免费听助手 · 知遥」，点 **开启无障碍权限**，在系统设置中找到「汽水音乐自动领取（知遥）」并打开。
4. 确认已安装汽水音乐并登录，点 **启动自动领取** 即可；过程中可随时点 **停止自动领取**。

> 首次使用建议先点一次「打开汽水音乐」，手动进入一次福利/免费听页面，确认当前版本入口文案能被识别，再启动自动领取。

## 二、功能

- **控件优先 + 比例坐标兜底**：能读到「免费听 / 跳过 / 领取奖励」等节点时直接模拟控件点击；广告页为 `SurfaceView` 渲染、无障碍读不到文字时，用 `dispatchGesture` 按比例坐标点击。
- **完整状态机**：拉起目标 App → 跳过开屏广告 → 定位「免费听 N 天」入口 → 等待广告（墙钟计时 + 倒计时节点识别 + 超时兜底）→ 点右上角「领取成功 ✕」胶囊 → 点弹窗「领取奖励」→ 循环下一支。
- **可调参数**：最多领取广告数、单支最短等待、单支超时兜底、动作间隔、是否自动拉起汽水音乐、是否顺便点「明日无损音质」。
- **比例坐标可配置**：4 组兜底坐标（领取成功胶囊 / 领取奖励 / 坚持退出 / 明日无损音质）均可在界面修改，并提供「3 秒后测试点击」验证，换机型无需重新编译。
- **实时日志与署名**：界面日志带「知遥 · ZhiYao」署名头，记录每步识别与点击结果，方便按机型微调。
- **可复现构建**：纯 `aapt2 + javac + d8 + zipalign + apksigner` 脚本，无需 Gradle 与外网依赖。

## 三、工作原理

```
启动（知遥 · 无障碍服务）
   └─ 拉起 com.luna.music
        └─ 跳过开屏广告（识别「跳过」节点）
             └─ 控件树扫描：免费听 / 看广告 / 领时长 / 福利中心
                  └─ 点击可点击祖先节点 → 进入广告等待
                       ├─ 周期性扫描「领取成功 / 可领取奖励 / N秒后可领取」
                       ├─ 倒计时归零 或 达最短等待 或 超时兜底
                       └─ 手势点击 (0.924, 0.073) 右上角胶囊
                            → 延迟后点击 (0.500, 0.552)「领取奖励」
                            → 回到主界面，计数 +1，循环
```

默认比例坐标参考自开源项目在 **1260×2800** 分辨率上的实测值；不同屏幕请按比例微调：

| 目标 | 默认比例 (x, y) |
| --- | --- |
| 右上角「领取成功 ✕」胶囊 | `0.924, 0.073` |
| 弹窗「领取奖励」 | `0.500, 0.552` |
| 挽留弹窗「坚持退出」 | `0.500, 0.613` |
| 「看 X 个视频 享明日无损音质」 | `0.500, 0.935` |

## 四、开源参考

详细调研与借鉴说明见 [`docs/REFERENCES.md`](docs/REFERENCES.md)。主要参考：

| 开源项目 | 借鉴内容 |
| --- | --- |
| [lc168955-stack/qishui-AutoJs6-assistant](https://github.com/lc168955-stack/qishui-AutoJs6-assistant) | 目标包名、关键 Activity、广告页 `SurfaceView` 特性、两段式领取、比例坐标、墙钟计时 |
| [yangmiemie579/fuckqishuishui-miemie](https://github.com/yangmiemie579/fuckqishuishui-miemie) | 福利入口与循环任务流拆分、按版本适配思路 |
| [gkd-kit/gkd](https://github.com/gkd-kit/gkd) | 无障碍节点匹配 + 按包名限定作用域 |
| [LGH1996/TapClick](https://github.com/LGH1996/TapClick) | 控件优先、坐标兜底的降级策略 |

本项目为原生 Java 重写，未复制上述项目源码或使用其模板图片。

## 五、从源码构建

需要本机 JDK 8+（推荐 21）与 Android SDK（含 `build-tools;37.0.0`、`platforms;android-35`）：

```bash
python tools/make_icon.py      # 可选：重新生成带「知遥」署名的启动图标
python tools/build_apk.py      # 输出 dist-zhiyao/QishuiMusicHelper-v1.0.0-ZhiYao.apk
```

构建脚本会自动生成临时签名证书 `CN=ZhiYao`（仅在临时构建目录，不入库），并通过 `apksigner verify`、`aapt dump badging`、`zipalign -c` 校验成品。可用环境变量覆盖 `ANDROID_HOME`、`JAVA_HOME`、`ANDROID_BUILD_TOOLS`、`ANDROID_PLATFORM`。

## 六、目录结构

```
QishuiMusicHelper-ZhiYao/
├─ app/src/main/
│  ├─ AndroidManifest.xml
│  ├─ java/com/zhiyao/qishuihelper/
│  │  ├─ MainActivity.java                # 主界面、参数、署名与日志
│  │  ├─ QishuiAccessibilityService.java  # 无障碍状态机与手势点击
│  │  ├─ Config.java                      # 本地配置持久化
│  │  └─ AppLog.java                      # 进程内共享日志
│  └─ res/                                 # 布局、配色、图标、无障碍服务配置
├─ dist-zhiyao/
│  └─ QishuiMusicHelper-v1.0.0-ZhiYao.apk # 已签名可安装 APK
├─ docs/REFERENCES.md                     # 开源参考调研
├─ tools/
│  ├─ build_apk.py                        # 一键构建脚本
│  └─ make_icon.py                        # 图标生成脚本
├─ LICENSE                                # MIT · Copyright (c) 2026 知遥
└─ README.md
```

## 七、免责声明

本项目仅用于个人学习与技术交流，**自动化操作可能违反汽水音乐的用户协议或广告规则**，由此产生的账号限制、权益失效等后果由使用者自行承担。作者「知遥」不对任何滥用行为负责，也不提供绕过风控、批量刷量或牟利用途的支持。项目不含任何联网、扣费、窃取账号数据的代码，全部源码可审计。

---

**Made with ♥ by 知遥（ZhiYao） · GitHub: [@linjianyi1998](https://github.com/linjianyi1998)**
