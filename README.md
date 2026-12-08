<p align="center">
<img alt="ZFile" src="https://cdn.jun6.net/2021/04/21/69a89344e2a84.png" height="150">
<br>
ZFile 是基于 Java 的在线网盘程序，可挂载多种存储源，在浏览器中管理文件和预览媒体。
</p>

[在线预览](https://zfile.vip) · [使用文档](https://docs.zfile.vip) · [社区](https://bbs.zfile.vip) · [后端源码](https://github.com/zfile-dev/zfile) · [前端源码](https://github.com/zfile-dev/zfile-vue) · [MIT 许可](LICENSE)

GitHub 上的 ZFile 开源版从完整版中提取免费功能，源码仅供学习参考，按 MIT 许可证分发。正式发行版的功能和交付内容以官网发布为准。

## 主要功能

- 同时挂载多个存储源，支持本地存储、S3 及兼容对象存储、FTP、SFTP、SMB、WebDAV、OneDrive、SharePoint、Google Drive 和多家网盘。
- 支持拖拽或粘贴上传，以及批量选择、移动、复制和删除文件。
- 支持在线预览图片、音视频和文本，提供图片画廊和调用本地播放器的入口。
- 支持生成短链、永久直链和二维码，可隐藏文件、设置目录密码和显示目录说明。
- 后台登录支持验证码和双重认证。文件页、登录页和管理后台可分别配置自定义 JS 与 CSS。

## 快速开始

各平台安装包和完整部署步骤见 [ZFile 文档](https://docs.zfile.vip)。

### 从源码运行开源版

1. 在后端仓库根目录使用 JDK 25 和 Maven 3.9 运行 `mvn package`。
2. 获取同版本的前端源码，按前端 README 安装依赖并执行 `pnpm build`，将 `dist/` 中的内容复制到后端根目录的 `static/`。
3. 在后端根目录运行 `java -jar target/zfile-<版本号>.jar`，将文件名替换为实际构建产物。浏览器访问 `http://localhost:8080` 完成安装。

同版本的开源版与官方完整版共用数据库结构。切换前先备份数据库，停止原实例，再让新实例连接原数据库。捐赠功能仅在支持这些功能的正式发行版中生效。

## 支持作者

如果本项目对你有帮助，请作者喝杯咖啡吧。

<img src="https://cdn.jun6.net/2021/03/27/152704e91f13d.png" width="400" alt="赞助我">

## 开发工具赞助

<a href="https://www.jetbrains.com/?from=zfile"><img src="https://cdn.jun6.net/2021/04/21/26e410d60b0b0.png?1=1" width="100px"></a>
