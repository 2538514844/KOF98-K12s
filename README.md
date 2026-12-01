# KOF98-K12s

面向 Android 横屏手机的《拳皇97 / 98 / 97风云再起》前端，使用固定 FinalBurn Neo 核心。当前版本 **v0.30-kof97plus**，最低 Android 8.0，仅支持 **arm64-v8a**。

## v0.30 三游戏版本

- 从下方 GitHub Releases 下载并覆盖安装 APK，启动页选择游戏，再导入对应 `KOF98-data.zip` / `KOF97-data.zip` / `KOF97PLS-data.zip`。已有98数据无需重新导入。
- 风云再起使用FBNeo真实 `kof97pls` 驱动，非重出江湖（kof97oro）。独立目录 `files/game97pls`；97和98目录不变，三游戏五机型共15种存档路径互相隔离。
- **选大蛇：进入人物选择，从默认草薙京连续向左7次，停在问号处，按A确认。** 已使用实际核心只发送按键完成选人、对战、移动、攻击及存读档验证，没有修改角色RAM。
- 97、风云再起只提供文字表。风云再起额外提供大蛇选择和基本按键；普通角色以原版97表为参考，改版指令未逐条认证。98原演示保留。
- 蓝牙双方需同版、同游戏；握手拒绝97/98/风云再起混连与不同核心/ROM身份。暂停后可返回游戏库。
- 本地验证：10组host回归，49项Robolectric框架测试，生产JNI桌面实测三游戏×五机型、9次MVS投币、音画及状态往返。原APK的347项既有payload一致。
- 未连接Android真机，未进行真实双手机蓝牙测试。使用和复现步骤见 [风云再起说明](docs/kof97plus-v0.30.md)。

复现数据包：`python scripts/package-kof97pls.py --rom <完整kof97pls.zip>`。下载站的分离包只有3个改版芯片，不能直接使用，须按FBNeo清单补齐原版97的10个共用芯片；导入器对13个芯片逐个校验。APK不含ROM、BIOS或密钥。

v0.30 同时包含此前 v0.27/v0.28 的蓝牙同步与显示改进。发布附件提供 APK、校验和及验证报告；ROM 和 BIOS 由用户自行准备。

## 下载与使用

从 [GitHub Releases 下载最新版 APK](https://github.com/2538514844/KOF98-K12s/releases/latest/download/KOF98-K12s.apk)。使用本仓库签名版本的用户可以直接覆盖安装，已有游戏数据、存档和按键布局保留。

首次使用在启动页选择游戏，导入对应的 `KOF98-data.zip`、`KOF97-data.zip` 或 `KOF97PLS-data.zip`。APK 和本仓库不包含游戏 ROM 或 BIOS；导入器按既有数据包清单和 SHA-256 严格校验，不能直接导入任意 ROM ZIP。已有数据包的用户可以继续使用，升级无需重新导入。

- 五种机型/地区：AES_EUR、AES_JAP、MVS_EUR、MVS_USA、MVS_JAP，独立存档。
- 八方向摇杆、A/B/C/D 多点触控及单拇指相邻双键；新增小号 MAX 键，一键同时按 A+B+C。所有控件支持位置和大小编辑，街机模式提供投币。
- 蓝牙双人对战，支持单挑和团队竞技；房主开房，另一方选择房主加入，可交换左右席位。
- 经典 4:3、全屏及保持比例设置，按键透明度可调。
- 98 中文出招表：51 个角色及形态、275 条指令和离线练习回放；97 为 310 条文字指令，风云再起增加大蛇选择与基本按键说明。
- 自动保存/恢复、暂停和重载游戏。
- 可选输入调试，记录触点、摇杆判定和实际核心输入，支持导出 ZIP。

本版本包含的 **v0.28 蓝牙改进** 在开局自动选择 2–4 帧联机缓冲，增加短暂后台恢复时的双方就绪同步，并扩充音频和连接耗时记录。两台手机需要安装同一版。桌面模拟中，高延迟和开局可测的抖动得到缓解；真实蓝牙效果仍需双机复测。详见 [测试版说明](docs/release-notes-v0.28.md)、[优化与模拟报告](docs/bluetooth-pacing-v0.28.md)和[更新记录](CHANGELOG.md)。MAX 键及此前输入改进的用法见 [MAX 键说明](docs/max-button-v0.26.md)和[输入调试使用方法](docs/input-debug.md)。

## 从源码构建（Windows）

需要 Python 3.11+、JDK 21、Android SDK Platform 35 / Build-Tools 35.0.1，以及 Zig 0.14.1。环境变量均可自行指定，不依赖原开发机器目录。

```powershell
$env:K98_SDK = 'G:\AndroidTools'
$env:K98_JDK = $env:JAVA_HOME
python -m pip install --target tooling ziglang==0.14.1
```

下载本仓库 Release 的 APK 至 `release/KOF98-K12s.apk`。从中提取经过 SHA-256 固定校验的、未修改的 FBNeo 核心：

```powershell
python scripts/prepare-runtime.py --from-apk release/KOF98-K12s.apk
python android/package.py --apk-only
```

输出：`release/KOF98-K12s.apk`。`--apk-only` 不需要游戏数据；构建将编译 Java、JNI 桥接层，进行 DEX、16 KiB ZIP 对齐和 APK v2/v3 签名。首次构建自动生成本机密钥，保存在被 Git 忽略的 `android/signing/`。自行生成的密钥不能覆盖安装由发布者密钥签名的版本。

可用 `K98_ZIG` 指定另一处 Zig 0.14.1 可执行文件。核心原始源码、固定版本与许可证见 [THIRD_PARTY.md](THIRD_PARTY.md)。仓库不保存发布签名私钥、用户存档、工具缓存或本机日志。

## 验证

```powershell
python scripts/test-host.py
python scripts/verify-apk.py release/KOF98-K12s.apk
```

Android 控件/窗口与 Canvas 测试使用 Gradle 8.12、Robolectric 4.14.1、API 28。先构建 APK，再执行：

```powershell
$env:GRADLE_USER_HOME = "$PWD/tooling/ui-gradle"
gradle -p host/settings-ui --console plain test
```

首次运行测试需要下载测试依赖。v0.28 已通过 9 组主机回归、42 项 Android 框架测试及 APK 签名、16 KiB 对齐和同签名升级检查。12 种场景的新旧双端模拟核对了 17,280 个玩家帧，输入值和顺序全部匹配发送记录。完整退回桌面后再战也已模拟。运行 python scripts/simulate-bluetooth.py 可复现当前版本；本轮尚未连接真实手机。详见 [v0.28 验证报告](docs/verification-v0.28.json)。

## 目录

| 目录 | 内容 |
|---|---|
| `android/src` | Activity、游戏画面、设置、触控和出招表 |
| `android/jni` | libretro JNI 桥接和最小 C 运行时 |
| `android/assets` | 中文指令、离线演示和第三方声明 |
| `host` | 回归测试、素材录制与编码工具、libretro 头文件 |
| `scripts` | 核心提取、测试和 APK 核验工具 |

录制工具需要单独准备本地游戏数据和 Windows 模拟核心；常规 APK 构建直接使用已提交的演示素材。此项目不是 SNK 官方手机版。
