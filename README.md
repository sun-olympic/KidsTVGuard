# KidsTVGuard · 小米电视家长锁

在手机上决定孩子**这次能看多久**，也能给电视的导航管理、应用安装、系统设置和投屏加锁。家长在手机上输入密码，绑定后可一键授权。iPhone 和安卓手机都能用，无需安装手机应用或注册账号。

**[下载 TVLock.apk · v1.5.1](https://github.com/sun-olympic/KidsTVGuard/releases/download/v1.5.1/TVLock.apk)** · [电视型号与系统版本](#电视型号与系统版本) · [安装教程](#安装) · [首次设密与绑定](#首次设密与绑定) · [日常使用](#日常使用) · [常见问题](#常见问题)

> **安装前请确认**　当前实测机型为小米电视 4A，运行 Android 6.0.1。手机和电视需在同一可信家庭局域网，当前不支持从外网控制。

## 使用截图

比如，先给孩子 30 分钟，临时再加 15 分钟。到点后，家长可以在同一部手机上选择下一次观看时长。

| 扫码授权 30 分钟 | 控制页加时 15 分钟 | 锁屏后重新授权 |
| :---: | :---: | :---: |
| <a href="docs/screenshots/start.png"><img src="docs/screenshots/start.png" width="250" alt="选择 30 分钟并授权观看"></a> | <a href="docs/screenshots/control.png"><img src="docs/screenshots/control.png" width="250" alt="控制页显示剩余 45 分钟，可立即锁屏"></a> | <a href="docs/screenshots/locked.png"><img src="docs/screenshots/locked.png" width="250" alt="已锁屏，可解锁并授权新时长"></a> |

本文截图来自 v1.5.1 手机网页，使用模拟数据在 Chrome 移动视口下截取。点图可查看原图。

## 功能介绍

| 家长想做什么 | 电视和手机如何配合 |
| --- | --- |
| 防止孩子把隐藏的频道加回来 | 进入「导航管理」必须扫码授权，离开再进会重新上锁。已有的频道布局保持不变。 |
| 减少首页短视频 | 识别到小米桌面的短视频频道后自动返回首页。只处理已适配的频道，不会主动删除频道或过滤其他 App 的内容。 |
| 管理应用安装、系统设置和无线投屏 | 三项默认加锁，可分别开关。进入可识别的前台页面时要求家长确认。 |
| 偶尔限制观看时间 | 平时不限时。家长授权后才开始倒计时，支持 15、30、45、60 分钟或自定义 1–360 分钟，记住上次选择。 |
| 不打断播放就能加时 | 用已绑定的浏览器打开收藏的控制页，查看剩余时间、加时或立即锁屏，无需重新扫码。 |
| 让多位家长管理 | 最多绑定 8 个浏览器。每位家长首次绑定时输入密码，以后扫码核对功能并点击授权即可。 |

## 电视型号与系统版本

KidsTVGuard v1.5.1 的实机测试环境如下。即使同为小米电视 4A，也建议核对系统和桌面版本。

| 项目 | 实测值 |
| --- | --- |
| 电视型号 | 小米电视 4A（型号标识 `MiTV4A`，设备代号 `matrix`） |
| Android 系统版本 | Android 6.0.1（API 23） |
| CPU 架构（ABI） | `armeabi-v7a`（32 位 ARM） |
| 小米原生桌面 | 版本 `3.50.1621`，包名 `com.mitv.tvhome` |

**能否安装**取决于系统版本和固件权限。[安装包声明](AndroidManifest.xml)的最低版本为 [Android 6.0（API 23）](https://developer.android.com/guide/topics/manifest/uses-sdk-element)。要启用完整保护，电视还需允许通过 ADB 授予 `DUMP` 诊断权限并启用无障碍服务。

**能否识别页面**还取决于桌面和系统应用。导航管理依赖小米桌面的页面名称，短视频自动退出依赖频道标识 `bilibili_short_movie`。其他机型、第三方桌面及不同固件尚未验证。系统或桌面更新后，建议重新检查这些功能。

## 安装

首次安装需要一台电脑、电视遥控器和家长手机。日常使用只需电视和手机。已经装过旧版的用户请看[覆盖升级](#覆盖升级)。

### 1. 准备安装文件

1. 下载并解压 [v1.5.1 项目 ZIP](https://github.com/sun-olympic/KidsTVGuard/archive/refs/tags/v1.5.1.zip)，找到包含 `setup-tv.sh` 的文件夹。
2. 在 [v1.5.1 发布页](https://github.com/sun-olympic/KidsTVGuard/releases/tag/v1.5.1) 下载 `TVLock.apk` 和 `TVLock.apk.sha256`，放进上述文件夹。源码压缩包里没有 APK。
3. 从 [Android 官方下载 SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools)，选择电脑对应的系统。解压后把整个 `platform-tools` 文件夹放在同一目录。使用发布版无需安装 Android Studio 或 JDK。

```text
KidsTVGuard-1.5.1/
├── TVLock.apk
├── TVLock.apk.sha256
├── setup-tv.sh
├── update-tv.sh
└── platform-tools/
    └── adb              # Windows 下为 adb.exe
```

在这个目录打开终端。也可以在终端输入 `cd` 和一个空格，把文件夹拖进窗口，再按回车。下面的命令适用于 macOS 和 Linux 的 Bash 或 Zsh。Windows 用户可用 Git Bash，命令不要直接粘贴到 PowerShell 或 CMD。请在同一终端窗口完成后续步骤。

```bash
if command -v shasum >/dev/null; then
  shasum -a 256 -c TVLock.apk.sha256
else
  sha256sum -c TVLock.apk.sha256
fi
./platform-tools/adb version
```

确认看到 `TVLock.apk: OK` 和 ADB 版本号。校验失败请停止安装，重新下载同一版本的两个文件。

### 2. 在电视上开启调试

1. 电视、电脑和手机接入同一个家庭网络。电视可以接网线，手机使用家中 Wi-Fi。请避开访客网络，确认三台设备能互相访问。
2. 在电视的「设置 → 网络」中查看当前 IPv4 地址。记下**电视的地址**，路由器的网关地址不能代替它。
3. 在小米电视 4A 上打开「设置 → 账号与安全 → ADB 调试」，选择「允许」。不同固件的菜单位置可能不同。以下步骤适用于支持网络 ADB 的电视。

### 3. 连接并核对设备

将示例地址 `192.0.2.10` 替换为刚记下的电视 IP。若电视显示了其他调试端口，也请替换 `5555`。

```bash
TV="192.0.2.10:5555"
./platform-tools/adb connect "$TV"
```

电视弹出「允许 USB 调试」时，确认连接来自自己的电脑，只允许本次。然后在电脑上检查连接状态和设备型号。

```bash
./platform-tools/adb -s "$TV" get-state
./platform-tools/adb -s "$TV" shell getprop ro.product.model
```

第一条应返回 `device`，第二条在适配机型上返回 `MiTV4A`。如果显示 `unauthorized` 或 `offline`，先看[常见问题](#常见问题)。确认目标电视正确后再安装。

<details>
<summary>如何查看电视的系统版本和小米桌面版本</summary>

在同一个终端运行以下只读命令，将结果与[实测环境](#电视型号与系统版本)对照。

```bash
# 设备代号、Android 版本、API 级别和 CPU 架构
./platform-tools/adb -s "$TV" shell getprop ro.product.device
./platform-tools/adb -s "$TV" shell getprop ro.build.version.release
./platform-tools/adb -s "$TV" shell getprop ro.build.version.sdk
./platform-tools/adb -s "$TV" shell getprop ro.product.cpu.abi

# 小米桌面版本
./platform-tools/adb -s "$TV" shell dumpsys package com.mitv.tvhome | grep -m 1 'versionName='
```

最后一条命令在实测桌面上会显示 `versionName=3.50.1621`。若无输出，请确认电视使用的是小米原生桌面。这个版本号只对应桌面应用，Android 系统版本请看 `ro.build.version.release` 的输出。

</details>

### 4. 安装 APK 并启用保护

```bash
./platform-tools/adb -s "$TV" install -r TVLock.apk
```

如果电视弹出安装提示，只确认本次「电视家长锁」安装。电脑显示 `Success` 后，还需要运行[设置脚本](setup-tv.sh)来启用保护。脚本会执行以下操作。

- 授予 `cn.home.tvguard` 系统诊断权限 `DUMP`，用于识别前台组件和小米桌面当前频道。
- 保留已启用的无障碍服务，追加并开启家长锁服务，用于显示授权界面、锁屏和返回首页。
- 打开「电视家长锁」。

在同一个终端中运行以下命令，工具目录仅对本次命令生效。

```bash
ANDROID_HOME="$PWD" bash ./setup-tv.sh "$TV"
```

首次安装应看到「首次设置家长密码」和二维码。**请家长立即完成设密**，避免其他人抢先扫码。

## 首次设密与绑定

| 首次设置密码 | 首次绑定手机 | 以后扫码授权 |
| :---: | :---: | :---: |
| <a href="docs/screenshots/create.png"><img src="docs/screenshots/create.png" width="250" alt="在手机上输入两次六位新密码"></a> | <a href="docs/screenshots/bind.png"><img src="docs/screenshots/bind.png" width="250" alt="勾选绑定这部家长手机"></a> | <a href="docs/screenshots/authorize.png"><img src="docs/screenshots/authorize.png" width="250" alt="已绑定的手机点击授权本次访问"></a> |

1. **设密**　扫描电视上的二维码，用 Safari 或 Chrome 普通窗口打开。输入两次六位数字密码，点「保存新密码」。电视进入保护设置，顶部应显示「保护运行中」。
2. **选择保护项目**　用遥控器上下键选中应用商店与安装、系统设置或无线投屏，按确定键切换并保存。导航管理始终加锁，短视频自动退出。
3. **绑定手机**　退出设置，打开电视首页的「导航管理」。扫码核对功能名称，输入家长密码，勾选「绑定这部家长手机」，点「授权本次访问」。只绑定孩子无法解锁的私人手机。
4. **收藏控制页**　手机显示「已授权并绑定」后，点「打开观看时间控制页」并收藏。请收藏以 `/control` 结尾的页面，扫码链接会过期。
5. **验证安装**　退出导航管理再进入。用同一个浏览器扫码，看到「使用本机绑定凭据」后点击授权。只扫码不会放行。退出导航管理后，无需改动任何频道。

确认保护正常后，在电脑执行以下命令断开连接，再到电视「账号与安全」关闭 ADB 调试。若系统设置已加锁，先扫码授权本次访问。关闭 ADB 后家长锁仍能工作。

```bash
./platform-tools/adb disconnect "$TV"
```

## 日常使用

### 从哪里开始

| 入口 | 适合的操作 |
| --- | --- |
| 电视进入受保护的功能 | 手机扫码，核对功能后点「授权本次访问」。退出后重新加锁。 |
| 电视打开「我的应用 → 电视家长锁」 | 扫码进入「观看限时与保护设置」，开始或重新计时。点「进入保护设置」可调整保护项目，不会重置计时。 |
| 已绑定手机的控制页 | 查看余量、开始限时、增加时间、立即锁屏、重新授权或结束限时。控制页只管理时间，不能批准安装或进入系统设置。 |

控制页地址为 `http://电视IP:38741/control`。把「电视IP」替换成电视的 IPv4 地址，也可以直接使用绑定时收藏的书签。电视开机、家长锁服务运行且已有绑定时可访问。页面在前台时每 5 秒同步一次，也可以点「刷新状态」。

### 加时和重新计时有什么区别

假设孩子还剩 **8 分钟**，你想让他再看一会儿。

| 操作 | 结果 |
| --- | --- |
| 控制页选「+ 15」，点「增加 15 分钟」 | 剩余约 **23 分钟**，原有时间保留。也可加 5、10、30 分钟或自定义，加时后不能超过 360 分钟。 |
| 重新扫电视管理页的码，点「重新计时 15 分钟」 | 从本次授权开始算 **15 分钟**，替换之前的 8 分钟。 |
| 控制页点「立即锁屏」并确认 | 清除剩余时间并锁屏。选择新时长，点「解锁并授权」后开始新一轮计时。 |
| 点「结束限时，恢复正常观看」并确认 | 恢复不限时观看，短视频和功能保护仍然生效。 |

### 到点后如何恢复观看

计时从手机授权成功开始，关掉手机网页不会停止计时。电视切换应用、暂停、待机和关机期间也计算时间。通常在剩余 1 分钟和 10 秒时提醒，授权 1 分钟时只在剩余 10 秒提醒。

- **「观看限时与保护设置」** 是管理入口，按返回可以退出，计时继续。
- **「本次观看时间已到」** 是锁屏。返回键只收起二维码，确定键重新显示。家长可以扫码续时，或从已绑定手机的控制页恢复观看。

到点时家长锁会让原播放器进入后台，发送暂停指令并请求音频焦点。部分第三方播放器、直播和投屏可能继续发声，外部 HDMI 信号源无法由电视暂停。解锁后若未自动续播，请按播放键。

<details>
<summary>关机重启后如何计算余量</summary>

电视每 10 秒保存一次余量，收到息屏或关机通知时立即保存。重启后会扣除启动耗时，并按原到期时间计算余量。若系统时间明显落后，会显示「正在核对电视时间」并暂停观看。校时后仍有余量时自动解除这层锁屏。等待超过 90 秒、余量用完或无法可靠恢复时，需家长重新授权。

</details>

## 常见问题

| 现象 | 建议操作 |
| --- | --- |
| 找不到 `adb` 或 `setup-tv.sh` | 检查终端所在目录。`platform-tools` 应与 `setup-tv.sh` 同级，避免多套一层文件夹。另开终端后需重新设置 `TV` 变量。 |
| ADB 提示 `unauthorized` 或 `offline` | 唤醒电视，回到首页查看调试确认框。执行 `./platform-tools/adb disconnect "$TV"` 后重新连接。连接被拒绝时，核对 IP、调试端口和电视上的 ADB 开关。 |
| 已安装却提示「请检查无障碍服务与诊断权限」 | 重新连接 ADB，按安装第 4 步重新运行 `setup-tv.sh`。若脚本报告权限被系统拒绝，当前固件可能不支持该方式。 |
| 扫码后打不开或提示链接失效 | 二维码有效期 2 分钟。按遥控器确定键换码，用系统浏览器重新扫，允许本地网络访问。检查两台设备是否在同一 IPv4 子网，排除访客网络、无线隔离和 VPN 的影响。 |
| 电视掉线，系统设置又被锁住 | 先恢复原家庭网络，或把电视用网线接到路由器 LAN 口，再按确定键换码。此版本没有遥控器输密码的备用入口。 |
| 控制页显示「此浏览器未绑定」 | 用原浏览器的普通窗口打开。无痕模式、清除站点数据、切换浏览器或电视 IP 变化都可能需要重新绑定。地址改变后请更新书签。 |
| 可以扫码但没有绑定选项 | 确认浏览器允许站点存储。若电视端口 `38741` 被占用，扫码会改用临时端口，只支持密码授权，固定控制页暂时不可用。 |
| 手机丢失或绑定数量已满 | 用另一部手机扫电视家长锁的码，用密码进入保护设置，选择「解除全部手机绑定」，再扫码输入密码确认。其余手机需重新绑定。修改家长密码也会解除全部绑定。 |

连续输错密码 5 次需等待 60 秒。清除手机浏览器数据只删除该浏览器的凭据，不会释放电视上的绑定名额。

## 覆盖升级

请使用与已安装版本签名一致的 APK，保留应用数据。自行构建的 APK 通常与发布版签名不同，无法互相覆盖。遇到签名不匹配请先核对来源，避免卸载丢失密码和绑定。

下载并校验新版安装包，按[安装](#安装)第 1–3 步准备工具并连接电视。型号为 `MiTV4A` 且电脑有 `shasum` 时，可使用[升级脚本](update-tv.sh)核对 APK、诊断权限和无障碍服务。

```bash
ANDROID_HOME="$PWD" bash ./update-tv.sh "$TV"
```

电脑没有 `shasum` 时，可按安装第 4 步用 `install -r` 覆盖安装并重新检查保护状态。完成后断开 ADB 并关闭电视调试。

> **从 1.5.0 升至 1.5.1**　旧版未保存可靠的重启余量。升级前正在限时的电视会先锁屏，请家长重新授权。原本不限时或已锁屏的状态保持不变。

## 隐私与保护范围

- **网络**　授权网页和脚本随 APK 提供，无需云端服务。仅在可信家庭局域网使用。网页通过 HTTP 加载，网络中的攻击者可能篡改脚本。不要转发二维码、映射端口到公网或在公共网络中操作。
- **权限**　诊断权限可读取系统诊断信息。家长锁在内存中匹配前台组件和频道标志，不记录视频内容。无障碍服务被关闭或应用被强停后，保护可能失效。
- **限制**　应用按前台页面识别功能。静默安装、ADB 安装、后台投屏和部分弹窗可能不触发授权，原画面可能短暂出现。家长锁无法阻止自身被卸载或撤销权限。

<details>
<summary>密码和绑定凭据如何保存</summary>

电视保存带随机盐的密码校验值。二维码包含一次性随机值和公钥摘要，不含密码或绑定密钥。手机用 RSA-OAEP 加密本次请求。首次绑定时，浏览器生成独立的 256 位随机密钥，验证成功后保存在当前浏览器和电视应用的私有存储中。

后续扫码授权使用 HMAC-SHA256 响应一次性挑战，控制页用 AES-GCM 保护操作和状态。绑定依赖浏览器站点数据，持有已解锁手机的人也可以授权。解除所有绑定后，没有扫码请求时电视停止监听控制端口。

</details>

<details>
<summary>撤销诊断权限或卸载</summary>

先按安装第 3 步连接电视。以下两项按需选择。只撤销诊断权限可能导致短视频和其他应用页面无法识别。

```bash
./platform-tools/adb -s "$TV" shell pm revoke cn.home.tvguard android.permission.DUMP
```

如需完全移除，可在电视应用管理中卸载「电视家长锁」，也可执行下方命令。卸载会清除密码、手机绑定和计时数据，之前手动隐藏的频道不会自动恢复。

```bash
ANDROID_HOME="$PWD" bash ./setup-tv.sh "$TV" remove
```

操作完成后请断开 ADB 并关闭电视调试。

</details>

## 构建和测试

使用 Bash、JDK 20、Android SDK Platform 35、Build Tools 35.0.0、OpenSSL 和 zip。设置 `JAVA_HOME_TV` 和 `ANDROID_HOME`，分别指向 JDK 与完整 Android SDK 目录，确保 `java` 和 `javac` 在 PATH 中可用。

```bash
bash ./test.sh
bash ./build.sh
```

- `test.sh` 验证频道识别、功能锁、手机授权有效期和计时恢复。安装 Node.js、Playwright 及 Chromium、WebKit 后，可继续运行 `node tests/phone-test.cjs`。浏览器测试在本机回环地址运行，使用模拟密码。
- `build.sh` 生成 `TVLock.apk`。首次构建在 `.signing/` 创建签名材料，请私下备份并沿用同一签名，不要提交到仓库。`tests/replay-build.py` 只用于单次页面回放测试。

## 许可证

KidsTVGuard 的原创代码和文档采用 [MIT 许可证](LICENSE)。第三方库保留各自的版权声明和许可条款，详见 [Nayuki QR Code generator 1.8.0](assets/qr-license.txt) 和 [node-forge 1.4.5](assets/forge-license.txt)。
