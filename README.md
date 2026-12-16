<p align="center">
<img alt="ZFile" src="https://cdn.jun6.net/2021/04/21/69a89344e2a84.png" height="150">
<br>
ZFile 是基于 Java 的在线网盘程序，可挂载多种存储源，在浏览器中管理文件和预览媒体。
</p>

[在线预览](https://zfile.vip) · [使用文档](https://docs.zfile.vip) · [社区](https://bbs.zfile.vip) · [后端源码](https://github.com/zfile-dev/zfile) · [前端源码](https://github.com/zfile-dev/zfile-vue) · [MIT 许可](LICENSE)

GitHub 上的 ZFile 开源版从完整版中提取免费功能，源码仅供学习参考，按 MIT 许可证分发。正式发行版的功能和交付内容以官网发布为准。

## 主要功能

- 同时挂载多个存储源，支持本地存储、S3 及兼容对象存储、FTP、SFTP、SMB、WebDAV、CloudDrive2、OneDrive、SharePoint、Google Drive 和多家网盘。
- 支持拖拽或粘贴上传，以及批量选择、移动、复制和删除文件。
- 支持在线预览图片、音视频和文本，提供图片画廊和调用本地播放器的入口。
- 支持生成短链、永久直链和二维码，可隐藏文件、设置目录密码和显示目录说明。
- 后台登录支持验证码和双重认证。文件页、登录页和管理后台可分别配置自定义 JS 与 CSS。

## 快速开始

各平台安装包和完整部署步骤见 [ZFile 文档](https://docs.zfile.vip)。

### 挂载 CloudDrive2

1. 在 CloudDrive2 创建 API 令牌，授予列目录和读取权限。上传还需创建文件和写入权限，新建目录、复制、移动、重命名和删除按需授权。详见 [CloudDrive2 官方指南](https://www.clouddrive2.com/api/CloudDrive2_gRPC_API_Guide.html)。
2. 在 ZFile 后台新增存储源，选择「网盘 → CloudDrive2」。填写 ZFile 服务端能访问的地址（如 `http://127.0.0.1:19798`）和令牌原文，省略 `Bearer` 前缀。若两个服务在不同容器中，请使用可互访的地址。反向代理需在同一地址支持原生 gRPC 和 HTTP 文件下载，跨公网建议使用 HTTPS。
3. 基路径默认是 `/`，也可选定某个已挂载的目录。点击「测试连接」验证目录读取，保存后再验证下载和所需的写入操作。

上传始终由 ZFile 中转，下载和预览默认中转。在「增强配置 → 下载设置」中开启「直连下载（非中转）」后，浏览器会跳转到 CloudDrive2 下载文件。若浏览器无法访问上方填写的服务地址，可另填可信的对外下载地址。

**安全提示**　非中转模式会向下载或预览文件的用户暴露 CloudDrive2 原始 API 令牌。拿到令牌的人可以绕过 ZFile 使用该令牌的全部权限。仅推荐个人或可信内网使用。

复制和跨目录移动需要保留原名。同名冲突时可先重命名，再执行操作。CloudDrive2 的创建文件接口没有排他创建选项，非覆盖上传会先检查目标是否存在，其他客户端并发写入同一路径时仍可能发生冲突。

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
