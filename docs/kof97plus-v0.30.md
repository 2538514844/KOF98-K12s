# v0.30 风云再起使用说明

1. 覆盖安装 `KOF98-K12s.apk`，包名local.k98，沿用本机原签名，无需卸载原版。
2. 启动页「选择游戏」选「拳皇97 · 风云再起」，导入 `KOF97PLS-data.zip`，然后开始游戏。
3. 家用模式选择SINGLE PLAY可打电脑，SINGLE VS用于双人。人物选择默认草薙京，向左连续7次到问号，按A确认大蛇。选择ADVANCED/EXTRA后才进入人物选择。
4. 97/98/风云再起数据、存档互不覆盖。蓝牙双方同APK、同游戏；单挑/团队菜单输入已按真实核心截图核对，但未做真实无线双机验收。
5. 97系列只做文字表；风云再起增加大蛇选择与基本按键。普通角色参考原版97文字表，不承诺所有改版招式和连段。

## 输入包与身份

FBNeo源文件d_neogeo.cpp明确将kof97pls标作「風雲再起 Plus」，kof97oro标作「重出江湖 Plus 2003」。本版本只接入前者。固定核心不变。

本地验证所用的原始kof97pls.zip为分离包（1,430,577字节），仅包含kf97-p1p.bin、kf97-p2p.bin、kf97-s1p.bin。用已验证原版97的10个共用芯片按驱动清单组成完整包，13项长度/CRC匹配，导入器逐芯片SHA-256验证。完整包SHA-256：f78e4f20bbb8c301510f6567b7eba5b4f4006c2892f7a7d477e78cd5d9cf7fdb。

独立包包含roms/kof97pls.zip、roms/neogeo.zip、system/fbneo/patched/neogeo.zip。手机已有98数据时，也可导入完整内层kof97pls.zip。分离包会被拒绝。

## 复现

```powershell
python android/package.py --apk-only
python scripts/package-kof97pls.py --rom <完整kof97pls.zip>
python scripts/test-host.py
python scripts/test-dual-games.py --rom <kof97.zip> --plus <完整kof97pls.zip> --plus-split <分离kof97pls.zip> --data-pack release/KOF97-data.zip --plus-data-pack release/KOF97PLS-data.zip --output <测试目录> --gcc <gcc.exe>
python scripts/verify-apk.py release/KOF98-K12s.apk --baseline <原98APK> --allow-kof97plus
```

真实JNI验证：三游戏×五机型的地区/机型RAM、9次投币、非静音音频、304×224视频、状态往返与无效gameId拒绝。OrochiNativeTest只发送按键完成大蛇选人和SINGLE VS；同存档同输入的像素回放一致，左右输入结果不同，截图检查确认角色为大蛇并移动/攻击。导入器验证独立包/内层包、6类错误、缺BIOS和中途提交回滚，并拒绝原版/改版错配及分离包。49项框架测试覆盖入口恢复、文字大蛇、15种存档、97/风云再起身份拒绝和98旧演示。

这些结果来自Windows固定FBNeo和Robolectric，尚未Android真机或真实蓝牙测试。
