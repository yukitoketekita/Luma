<p align="center"><img src="luma.svg" width="104" alt="浅蓝雪花"></p>
<h1 align="center">浮光 · Luma</h1>
<p align="center"><a href="../README.md">English</a> · 简体中文 · <a href="README.ja.md">日本語</a></p>

浮光是为 Android 10 及以上手机和平板设计的悬浮启动器。从雪花滑向应用图标，松手即可启动。滑回中心即可取消。六个快捷应用会随悬浮键位置排成圆环或扇形。

## 安装与配置

1. 登录 GitHub，在 [Build Luma](https://github.com/yukitoketekita/Luma/actions/workflows/build.yml) 打开成功的构建，下载 Artifacts 下的 **Luma-debug**，解压并安装 APK。测试包的签名可能不同，无法覆盖安装时请留意卸载会清除配置。
2. 在**快捷应用**中按名称或包名搜索，选择最多六个应用。点击已选应用可以更换、移除或请求小窗启动。系统可能忽略小窗请求。
3. 在**概览**中打开无障碍设置，启用浮光。
4. 在**外观**中调整图标颜色、形状、直径、闲置透明度和动效。跨窗口模糊需要 Android 12 及以上且系统支持，不支持时背景保持透明。

## 默认手势

| 操作 | 功能 |
| --- | --- |
| 单击 | 展开菜单 |
| 双击 | 最近任务 |
| 长按半秒 | 系统截图 |
| 滑向图标并松手 | 启动应用 |
| 双击并按住拖动 | 自由移动，松手停在原位 |

前四项可在**手势**中重新绑定。横竖屏分别保存位置。

## 权限与隐私

无障碍服务用于显示悬浮键和执行用户指定的系统操作，不申请读取窗口内容。应用选择器查询可启动的应用，设置仅保存在本机，无联网权限。可在系统设置中关闭无障碍服务。

## 开发与许可

使用 JDK 17、Android SDK 35 和 Gradle 8.11.1，在项目根目录执行 `gradle :app:assembleDebug`。详见[构建与测试](../README.md#build-and-test)。提交问题时请附设备型号、系统版本、屏幕方向和复现步骤。

[MIT 许可](../LICENSE) · [源码声明](LICENSE-source) · 雪花图标改编自 Kryston Schwarze 的 [coolicons](https://github.com/krystonschwarze/coolicons)，遵循 [MIT 许可](../LICENSE-coolicons)。
