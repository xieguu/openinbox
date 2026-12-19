# OpenInbox Android 原生客户端

专为已部署的 **OpenInbox**（Cloudflare Workers + D1）打造的纯原生 Android 邮箱客户端，使用 **Kotlin + Jetpack Compose (Material 3)** 构建，无需改动服务端即可直接对接现有 `/api/*` 接口。

## 核心特性

- **内置专属服务器地址**：默认连接 `https://openinbox.2971859518.workers.dev`，打开即登录，支持随时在登录页右上角或设置中切换自定义域名。
- **持久免重复登录**：基于持久化 Cookie 存储与自动 CSRF 双重校验握手，完整支持服务端 30 天滑动续期会话、TOTP 两步验证（2FA）与初始密码修改。
- **原生收发信体验**：
  - 多邮箱/共享收件箱切换与各文件夹未读角标（收件箱、星标、已发送、草稿箱、稍后处理、归档、所有邮件、垃圾邮件、回收站）。
  - 自定义彩色标签查看、创建与邮件打标。
  - 搜索语法支持（关键词、`is:unread`、`has:attachment`、`is:starred` 等）。
  - 会话折叠/展开阅读、安全沙箱 HTML 邮件渲染（默认拦截外部追踪图片，支持一键加载远程图片与内联 `cid:` 附件展示）、SPF/DKIM/DMARC 认证详情与内部备注。
  - 原生写信、回复、全部回复、转发、联系人自动补全、草稿保存与定时发送。
- **附件与系统级集成**：
  - 支持选取手机本地照片/文件上传附件（需服务端开启 R2 附件存储）以及下载打开邮件附件。
  - 支持接管系统 `mailto:` 邮件链接一键写信。
  - 内置免二次登录的「管理后台」入口（管理员可直接管理域名、收件箱、别名与发信通道）。
- **后台新邮件通知**：基于 Android `WorkManager` 后台定时检查新未读邮件并推送系统通知，点击通知直达对应会话。

## 本地构建

```powershell
.\gradlew.bat assembleRelease
```

构建产物位于：
`app\build\outputs\apk\release\app-release.apk`
