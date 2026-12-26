<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="https://zfile.vip/assets/logo/zfile-horizontal.dark.svg" />
  <source media="(prefers-color-scheme: light)" srcset="https://zfile.vip/assets/logo/zfile-horizontal.svg" />
  <img alt="ZFile" src="https://zfile.vip/assets/logo/zfile-horizontal.svg" height="80" />
</picture>

<br /><br />

**轻量化、高颜值的在线网盘与多存储聚合文件管理系统**

[![Release](https://img.shields.io/github/v/release/zfile-dev/zfile?style=flat-square&color=2563eb)](https://github.com/zfile-dev/zfile/releases)
[![License](https://img.shields.io/github/license/zfile-dev/zfile?style=flat-square&color=10b981)](LICENSE)
[![Java](https://img.shields.io/badge/Java-25-f97316?style=flat-square)](pom.xml)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-6db33f?style=flat-square)](pom.xml)
[![Stars](https://img.shields.io/github/stars/zfile-dev/zfile?style=flat-square)](https://github.com/zfile-dev/zfile/stargazers)
[![Downloads](https://img.shields.io/github/downloads/zfile-dev/zfile/total?style=flat-square)](https://github.com/zfile-dev/zfile/releases)
[![Docker Pulls](https://img.shields.io/docker/pulls/zhaojun1998/zfile-pro?style=flat-square&color=0ea5e9)](https://hub.docker.com/r/zhaojun1998/zfile-pro)

[官方网站](https://zfile.vip)&ensp;·&ensp;[在线演示](https://demo.zfile.vip)&ensp;·&ensp;[使用文档](https://docs.zfile.vip)&ensp;·&ensp;[交流社区](https://bbs.zfile.vip)&ensp;·&ensp;[前端源码](https://github.com/zfile-dev/zfile-vue)

</div>

> [!NOTE]
> 本仓库为 ZFile 开源版后端源码，提取自完整版的免费功能并按 [MIT 许可证](LICENSE)分发，适合学习、二次开发与自建部署。
> 开箱即用的全平台正式发行版（Windows / Linux / 群晖 DSM / 飞牛 fnOS / Docker）及完整功能说明以[官方网站](https://zfile.vip)与[使用文档](https://docs.zfile.vip)为准。同版本开源版与正式发行版共用数据库结构，切换前请先备份数据库。

---

## 界面预览

<table>
  <tr>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="https://zfile.vip/assets/zoom/preview/file-management/directory-tree.dark.webp" />
        <source media="(prefers-color-scheme: light)" srcset="https://zfile.vip/assets/zoom/preview/file-management/directory-tree.webp" />
        <img src="https://zfile.vip/assets/zoom/preview/file-management/directory-tree.webp" alt="目录树与文件列表" />
      </picture>
      <br /><sub>目录树与文件列表</sub>
    </td>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="https://zfile.vip/assets/zoom/preview/media-preview/gallery.dark.webp" />
        <source media="(prefers-color-scheme: light)" srcset="https://zfile.vip/assets/zoom/preview/media-preview/gallery.webp" />
        <img src="https://zfile.vip/assets/zoom/preview/media-preview/gallery.webp" alt="画廊模式" />
      </picture>
      <br /><sub>瀑布流图片画廊</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="https://zfile.vip/assets/zoom/preview/media-preview/music-preview.dark.webp" />
        <source media="(prefers-color-scheme: light)" srcset="https://zfile.vip/assets/zoom/preview/media-preview/music-preview.webp" />
        <img src="https://zfile.vip/assets/zoom/preview/media-preview/music-preview.webp" alt="沉浸式音乐播放器" />
      </picture>
      <br /><sub>沉浸式音乐播放器</sub>
    </td>
    <td align="center" width="50%">
      <picture>
        <source media="(prefers-color-scheme: dark)" srcset="https://zfile.vip/assets/zoom/preview/media-preview/video-preview.dark.webp" />
        <source media="(prefers-color-scheme: light)" srcset="https://zfile.vip/assets/zoom/preview/media-preview/video-preview.webp" />
        <img src="https://zfile.vip/assets/zoom/preview/media-preview/video-preview.webp" alt="视频预览" />
      </picture>
      <br /><sub>视频播放与播放列表</sub>
    </td>
  </tr>
</table>

---

## 核心特性

- **多存储源统一挂载**：单实例可同时挂载多个不同类型存储源，在同一界面中统一浏览、管理与分发文件。
- **现代文件管理与预览**：支持拖拽/粘贴上传、TUS 分片断点续传、批量移动/复制/删除与桌面级快捷键；内置图片画廊、音视频播放（可一键唤起 PotPlayer、IINA、VLC 等本地播放器）、文本/代码编辑、Markdown、PDF、3D 模型及 OnlyOffice 文档预览。
- **分享、直链与目录治理**：支持短链、永久直链与二维码生成，提供带提取码、有效期与访问次数限制的文件分享，以及收藏夹、文件隐藏规则、目录密码与目录 Readme 展示。
- **多用户与安全认证**：支持多用户与权限模板、自助注册与邮件验证、图片验证码与 Turnstile 人机验证、2FA 双重认证、Passkey 通行密钥，以及 OIDC / OAuth2 / 企业微信 / 钉钉单点登录（SSO）。
- **内置 MCP 服务（AI 集成）**：原生提供 `/api/mcp` 端点（Model Context Protocol），支持为 AI 助手（如 Claude、Cursor 等）签发独立密钥并按 `file:read`、`file:write`、`admin:read`、`admin:write` 分档授权，安全实现文件检索操作与站点运维。
- **多数据库与缓存支持**：默认内置 SQLite 零配置启动，也可切换 MySQL / MariaDB / PostgreSQL 并按需接入 Redis 缓存。

### 支持的存储源

| 分类 | 存储源 |
|---|---|
| **本地存储** | 本地文件系统 |
| **对象存储** | S3 通用协议、阿里云 OSS、腾讯云 COS、华为云 OBS、七牛云 KODO、又拍云 USS、MinIO、多吉云、雨云 |
| **网络协议** | FTP、SFTP、SMB、WebDAV |
| **云盘 / 聚合** | OneDrive（国际版 / 世纪互联）、SharePoint（国际版 / 世纪互联）、Google Drive、115 网盘、百度网盘、CloudDrive2 |

---

## 快速开始

### 方式一：Docker 部署（推荐）

完整安装向导与 Windows / Linux / 群晖 DSM / 飞牛 fnOS 部署方式见 [ZFile 安装文档](https://docs.zfile.vip/install/guide)。

将以下内容保存为 `compose.yaml`，执行 `docker compose up -d` 后访问 `http://localhost:8080` 完成初始化：

```yaml
services:
  zfile:
    image: zhaojun1998/zfile-pro
    container_name: zfile-pro
    restart: always
    ports:
      - "8080:8080"
    volumes:
      - /root/zfile-pro/db:/root/.zfile-v4/db
      - /root/zfile-pro/logs:/root/.zfile-v4/logs
      - /root/zfile-pro/file:/data/file
      # 如需自定义 application.properties，先在宿主机准备文件再取消下一行注释
      # - /root/zfile-pro/application.properties:/root/application.properties
```

### 方式二：从源码构建运行开源版

> [!TIP]
> 环境要求：**JDK 25**、**Maven 3.9+**，以及同版本的[前端源码](https://github.com/zfile-dev/zfile-vue)。

1. **打包后端**

   ```bash
   mvn package
   ```

2. **构建并整合前端静态资源**

   获取同版本的 [zfile-vue](https://github.com/zfile-dev/zfile-vue)，按前端 README 安装依赖并执行 `pnpm build`，将生成的 `dist/` 目录内容复制到后端运行目录下的 `static/` 文件夹中。

3. **启动服务**

   ```bash
   java -jar target/zfile-<版本号>.jar
   ```

   启动后访问 `http://localhost:8080` 进入安装引导。默认使用 SQLite（数据与日志位于 `~/.zfile-v4/`），如需切换 MySQL、PostgreSQL 或启用 Redis，可在 [application.properties](src/main/resources/application.properties) 中调整配置。

---

## 技术栈与结构

| 维度 | 选型 |
|---|---|
| 核心框架 | Java 25 · Spring Boot 4.2 · MyBatis-Plus 3.5 |
| 数据库与迁移 | SQLite（默认）· MySQL 5.7+ / MariaDB 10.4+ · PostgreSQL 10+ · Flyway |
| 缓存与鉴权 | Spring Cache · Redis（可选）· Sa-Token · WebAuthn (Passkey) · TOTP (2FA) |
| 文件与协议 | AWS SDK v2 · tus-java-server · JSch / SMBJ / Sardine · gRPC |

<details>
<summary>展开查看后端核心模块目录（<code>src/main/java/im/zhaojun/zfile/module/</code>）</summary>

```text
module/
├── config/         # 站点、显示、安全、上传等系统配置
├── storage/        # 22 种存储源驱动与统一文件操作抽象
├── link/           # 永久直链、短链与下载防盗链
├── share/          # 文件分享与提取码/有效期控制
├── favorite/       # 文件收藏
├── filter/         # 文件隐藏与过滤规则
├── password/       # 目录访问密码
├── readme/         # 目录说明文档
├── user/           # 多用户、登录策略、2FA 与 Passkey
├── registration/   # 自助注册与邮箱验证
├── permission/     # 权限定义与权限模板
├── sso/            # OIDC / OAuth2 / 企微 / 钉钉单点登录
├── onlyoffice/     # OnlyOffice 在线文档预览集成
├── mcp/            # 内置 MCP 服务、密钥与分档工具集
├── log/            # 登录日志与下载日志
└── monitor/        # 系统监控与诊断
```

</details>

---

## 参与贡献

- 反馈问题或提交建议请前往 [GitHub Issues](https://github.com/zfile-dev/zfile/issues)，安全漏洞请参考 [安全策略](.github/SECURITY.md)。
- 本项目使用 [MIT License](LICENSE) 开源，欢迎通过 Pull Request 参与改进。
