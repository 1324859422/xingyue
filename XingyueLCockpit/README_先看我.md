# 星越L 21款 银河小助手（Android Studio 工程 V1.0）

这是一个已经帮你整合好开源接口的第一版安卓工程，专门针对 **2021款吉利星越L（1920×720 / 8:3 横屏，Android 9+）**。

## 里面已经帮你集成好了什么？
1. **亿咖通车控接口桩（`glycar-api`）+ `GlyCar` / `CarProperties`**  
   复用自俄罗斯开源 MIT 项目 `Schum-io/Geely_Monjaro_Widgets`（已保留 `THIRD_PARTY_LICENSE_MonjaroWidgets.txt`），**不用自己去车机里扒 jar 包就能直接编译**！
2. **1920×720（8:3）横屏 Compose 界面**  
   包含 5 个页面：仪表总览、仪表投射、车控开关、快捷应用、系统诊断。
3. **自动降级保护（模拟模式）**  
   在手机、电脑模拟器，或车机没有系统签名/root 权限时，会自动显示模拟数据，绝不会闪退；装上车机且有权限时会自动连原厂 `GlyCar`。
4. **多屏仪表投射框架（`ClusterPresentation.kt`）**  
   自动列出车机上所有屏幕的 `Display ID` 和分辨率，支持选定屏幕一键投射 3 套皮肤主题。
5. **开机自启动（`BootReceiver.kt`）**  
   在「快捷应用」里一键开关开机自启动。

## 怎么打包成 APK 装到车机？（普通人 4 步版）
1. 解压这个 ZIP 到电脑一个**纯英文路径**的文件夹（比如 `D:\XingyueLCockpit`）。
2. 打开 **Android Studio** → 点 **Open** → 选中解压后的 `XingyueLCockpit` 文件夹。
3. 等待右下角 Gradle 自动下载依赖同步完成（第一次大约 3～10 分钟，保持联网）。
4. 点顶部菜单 **Build → Build Bundle(s) / APK(s) → Build APK(s)**，完成后把生成的 `app-debug.apk` 通过 ADB 装到车机：
   ```
   adb install -r app-debug.apk
   ```

## 安全提醒
- 实际测试**仪表投射**和**车控开关**时，请务必在**停车挂 P 挡**状态下进行。
- 如果车机提示部分车控没反应，先切到「系统诊断」页截图给我看 Android 版本和屏幕 Display ID，我再帮你针对你的车机版本微调属性 ID！

## 免电脑方案：手机用 GitHub 免费云端打包 APK
1. 登录 GitHub，新建一个仓库（公开/私有都免费，私有每月送 2000 分钟额度）。
2. 把解压后的**全部文件和文件夹**（包含 `.github/workflows/build.yml` 这个隐藏目录）上传到仓库的 `main` 分支。
   - *小提示：手机上传时注意勾选或确保 `.github` 文件夹也传上去了；如果不想漏文件，用电脑一次性推上去最稳。*
3. 点仓库顶部的 **Actions** 标签，等它跑完出现**绿色对勾**（约 3～5 分钟；也可以点 **Run workflow** 手动触发）。
4. 点进去这次运行记录，拉到最下面 **Artifacts**，点击 **`XingyueLCockpit-debug-apk`** 即可下载压缩包，解压得到 `app-debug.apk`。
5. 在安卓手机上用 **甲壳虫 ADB 助手** 或 **Bugjaeger** 连车机无线 ADB，直接把 `app-debug.apk` 推送安装到星越L 上！
